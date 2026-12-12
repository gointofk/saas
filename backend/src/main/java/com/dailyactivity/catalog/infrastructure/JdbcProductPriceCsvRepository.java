package com.dailyactivity.catalog.infrastructure;

import com.dailyactivity.catalog.domain.port.ProductPriceCsvRepository;
import com.dailyactivity.common.ApiException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;

@Repository
public class JdbcProductPriceCsvRepository implements ProductPriceCsvRepository {
    private static final String PRICE_TIERS = "'V1','V2','V3','V4','V5','V6'";
    private final NamedParameterJdbcTemplate jdbc;

    public JdbcProductPriceCsvRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ProductPrice> products(long merchantId, Filter filter, int limit) {
        return jdbc.query(productSql(filter) + " ORDER BY p.id LIMIT :limit",
                productParams(merchantId, filter).addValue("limit", limit), (rs, row) -> product(rs));
    }

    @Override
    public long productCount(long merchantId, Filter filter) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) " + productFrom(filter),
                productParams(merchantId, filter), Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public long quantityPriceCount(long merchantId, Filter filter) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM product p "
                        + "JOIN category c ON c.id=p.category_id AND c.merchant_id=p.merchant_id AND c.deleted=0 "
                        + "JOIN product_quantity_price qp ON qp.product_id=p.id AND qp.deleted=0 "
                        + "WHERE p.merchant_id=:merchantId AND p.deleted=0 AND p.product_type='regular' "
                        + "AND qp.tier IN (" + PRICE_TIERS + ")"
                        + filterSql(filter),
                productParams(merchantId, filter), Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public List<ProductPrice> productsByIds(long merchantId, List<Long> productIds) {
        if (productIds.isEmpty()) return List.of();
        return jdbc.query("SELECT p.id,p.sku,p.name,p.product_type,p.price_revision,p.base_price "
                        + "FROM product p WHERE p.merchant_id=:merchantId AND p.deleted=0 "
                        + "AND p.id IN (:ids) ORDER BY p.id",
                new MapSqlParameterSource("merchantId", merchantId).addValue("ids", productIds),
                (rs, row) -> product(rs));
    }

    @Override
    public List<ProductPrice> lockProducts(long merchantId, List<Long> productIds) {
        if (productIds.isEmpty()) return List.of();
        return jdbc.query("SELECT p.id,p.sku,p.name,p.product_type,p.price_revision,p.base_price "
                        + "FROM product p WHERE p.merchant_id=:merchantId AND p.deleted=0 "
                        + "AND p.id IN (:ids) ORDER BY p.id FOR UPDATE",
                new MapSqlParameterSource("merchantId", merchantId).addValue("ids", productIds),
                (rs, row) -> product(rs));
    }

    @Override
    public List<FixedPrice> fixedPrices(long merchantId, List<Long> productIds) {
        if (productIds.isEmpty()) return List.of();
        return jdbc.query("SELECT tp.product_id,tp.tier,tp.price FROM product_tier_price tp "
                        + "JOIN product p ON p.id=tp.product_id AND p.merchant_id=:merchantId AND p.deleted=0 "
                        + "WHERE tp.product_id IN (:ids) AND tp.tier IN (" + PRICE_TIERS + ") "
                        + "ORDER BY tp.product_id,tp.tier",
                new MapSqlParameterSource("merchantId", merchantId).addValue("ids", productIds),
                (rs, row) -> new FixedPrice(rs.getLong("product_id"), rs.getString("tier"),
                        rs.getBigDecimal("price")));
    }

    @Override
    public List<QuantityPrice> quantityPrices(long merchantId, List<Long> productIds) {
        if (productIds.isEmpty()) return List.of();
        return jdbc.query("SELECT qp.product_id,qp.tier,qp.min_quantity,qp.unit_price "
                        + "FROM product_quantity_price qp "
                        + "JOIN product p ON p.id=qp.product_id AND p.merchant_id=:merchantId AND p.deleted=0 "
                        + "WHERE qp.product_id IN (:ids) AND qp.deleted=0 AND qp.tier IN (" + PRICE_TIERS + ") "
                        + "ORDER BY qp.product_id,qp.tier,qp.min_quantity",
                new MapSqlParameterSource("merchantId", merchantId).addValue("ids", productIds),
                (rs, row) -> new QuantityPrice(rs.getLong("product_id"), rs.getString("tier"),
                        rs.getInt("min_quantity"), rs.getBigDecimal("unit_price")));
    }

    @Override
    public void updateBasePrice(long merchantId, long productId, BigDecimal price, long actorId) {
        int rows = jdbc.update("UPDATE product SET base_price=:price,updated_by_user_id=:actor,"
                        + "updated_by_type='seller',updated_at=UTC_TIMESTAMP(6) "
                        + "WHERE merchant_id=:merchantId AND id=:id AND deleted=0 AND product_type='regular'",
                new MapSqlParameterSource("merchantId", merchantId).addValue("id", productId)
                        .addValue("price", price).addValue("actor", actorId));
        if (rows != 1) throw ApiException.conflict("PRODUCT_CHANGED", "Product changed while importing prices.");
    }

    @Override
    public void updateFixedPrice(long merchantId, long productId, String tier, BigDecimal price, long actorId) {
        int rows = jdbc.update("UPDATE product_tier_price SET price=:price,updated_by_user_id=:actor,"
                        + "updated_by_type='seller',updated_at=UTC_TIMESTAMP(6) "
                        + "WHERE product_id=:id AND tier=:tier AND EXISTS ("
                        + "SELECT 1 FROM product p WHERE p.id=:id AND p.merchant_id=:merchantId "
                        + "AND p.deleted=0 AND p.product_type='regular')",
                new MapSqlParameterSource("merchantId", merchantId).addValue("id", productId)
                        .addValue("tier", tier).addValue("price", price).addValue("actor", actorId));
        if (rows != 1) throw ApiException.conflict("PRODUCT_CHANGED", "Product price changed while importing.");
    }

    @Override
    public void insertFixedPrice(long merchantId, long productId, String tier, BigDecimal price, long actorId) {
        int rows = jdbc.update("INSERT INTO product_tier_price(product_id,tier,price,created_by_user_id,updated_by_user_id) "
                        + "SELECT p.id,:tier,:price,:actor,:actor FROM product p WHERE p.id=:id "
                        + "AND p.merchant_id=:merchantId AND p.deleted=0 AND p.product_type='regular' "
                        + "ON DUPLICATE KEY UPDATE price=VALUES(price),updated_by_user_id=VALUES(updated_by_user_id),"
                        + "updated_by_type='seller',updated_at=UTC_TIMESTAMP(6)",
                new MapSqlParameterSource("merchantId", merchantId).addValue("id", productId)
                        .addValue("tier", tier).addValue("price", price).addValue("actor", actorId));
        if (rows < 1) throw ApiException.conflict("PRODUCT_CHANGED", "Product changed while importing prices.");
    }

    @Override
    public void deleteFixedPrice(long merchantId, long productId, String tier) {
        int rows = jdbc.update("DELETE FROM product_tier_price WHERE product_id=:id AND tier=:tier "
                        + "AND EXISTS (SELECT 1 FROM product p WHERE p.id=:id AND p.merchant_id=:merchantId "
                        + "AND p.deleted=0 AND p.product_type='regular')",
                new MapSqlParameterSource("merchantId", merchantId).addValue("id", productId)
                        .addValue("tier", tier));
        if (rows != 1) throw ApiException.conflict("PRODUCT_CHANGED", "Product price changed while importing.");
    }

    @Override
    public void updateQuantityPrice(long merchantId, long productId, String tier, int minQuantity,
                                    BigDecimal price, long actorId) {
        int rows = jdbc.update("UPDATE product_quantity_price SET unit_price=:price,updated_by_user_id=:actor,"
                        + "updated_by_type='seller',updated_at=UTC_TIMESTAMP(6) "
                        + "WHERE product_id=:id AND tier=:tier AND min_quantity=:min AND deleted=0 AND EXISTS ("
                        + "SELECT 1 FROM product p WHERE p.id=:id AND p.merchant_id=:merchantId "
                        + "AND p.deleted=0 AND p.product_type='regular')",
                new MapSqlParameterSource("merchantId", merchantId).addValue("id", productId)
                        .addValue("tier", tier).addValue("min", minQuantity).addValue("price", price)
                        .addValue("actor", actorId));
        if (rows != 1) throw ApiException.conflict("PRODUCT_CHANGED", "Product price changed while importing.");
    }

    @Override
    public void insertQuantityPrice(long merchantId, long productId, String tier, int minQuantity,
                                    BigDecimal price, long actorId) {
        int rows = jdbc.update("INSERT INTO product_quantity_price(product_id,tier,min_quantity,unit_price,"
                        + "created_by_user_id,updated_by_user_id) SELECT p.id,:tier,:min,:price,:actor,:actor "
                        + "FROM product p WHERE p.id=:id AND p.merchant_id=:merchantId AND p.deleted=0 "
                        + "AND p.product_type='regular'",
                new MapSqlParameterSource("merchantId", merchantId).addValue("id", productId)
                        .addValue("tier", tier).addValue("min", minQuantity).addValue("price", price)
                        .addValue("actor", actorId));
        if (rows != 1) throw ApiException.conflict("PRODUCT_CHANGED", "Product changed while importing prices.");
    }

    @Override
    public void deleteQuantityPrice(long merchantId, long productId, String tier, int minQuantity, long actorId) {
        int rows = jdbc.update("UPDATE product_quantity_price SET deleted=id,updated_by_user_id=:actor,"
                        + "updated_at=UTC_TIMESTAMP(6) WHERE product_id=:id AND tier=:tier "
                        + "AND min_quantity=:min AND deleted=0 AND EXISTS ("
                        + "SELECT 1 FROM product p WHERE p.id=:id AND p.merchant_id=:merchantId "
                        + "AND p.deleted=0 AND p.product_type='regular')",
                new MapSqlParameterSource("merchantId", merchantId).addValue("id", productId)
                        .addValue("tier", tier).addValue("min", minQuantity).addValue("actor", actorId));
        if (rows != 1) throw ApiException.conflict("PRODUCT_CHANGED", "Product price changed while importing.");
    }

    @Override
    public void markPricesChanged(long merchantId, List<Long> productIds, long actorId) {
        if (productIds.isEmpty()) return;
        int rows = jdbc.update("UPDATE product SET price_revision=price_revision+1,"
                        + "updated_by_user_id=:actor,updated_by_type='seller',updated_at=UTC_TIMESTAMP(6) "
                        + "WHERE merchant_id=:merchantId AND deleted=0 AND id IN (:ids)",
                new MapSqlParameterSource("merchantId", merchantId).addValue("ids", productIds)
                        .addValue("actor", actorId));
        if (rows != productIds.size())
            throw ApiException.conflict("PRODUCT_CHANGED", "Products changed while importing prices.");
    }

    private String productSql(Filter filter) {
        return "SELECT " + productColumns() + " " + productFrom(filter);
    }

    private String productFrom(Filter filter) {
        return "FROM product p JOIN category c ON c.id=p.category_id AND c.merchant_id=p.merchant_id "
                + "AND c.deleted=0 WHERE p.merchant_id=:merchantId AND p.deleted=0 AND p.product_type='regular'"
                + filterSql(filter);
    }

    private String productColumns() {
        return "p.id,p.sku,p.name,p.product_type,p.price_revision,p.base_price";
    }

    private String filterSql(Filter filter) {
        StringBuilder sql = new StringBuilder();
        if (filter == null) return "";
        if (filter.productType() != null && !"regular".equals(filter.productType())) sql.append(" AND 1=0");
        if (filter.categoryId() != null) sql.append(" AND p.category_id=:categoryId");
        if (filter.active() != null) sql.append(" AND p.active=:active");
        if (filter.query() != null && !filter.query().isBlank()) {
            sql.append(" AND (p.name LIKE :query OR p.sku LIKE :query)");
        }
        return sql.toString();
    }

    private MapSqlParameterSource productParams(long merchantId, Filter filter) {
        MapSqlParameterSource params = new MapSqlParameterSource("merchantId", merchantId);
        if (filter == null) return params;
        params.addValue("categoryId", filter.categoryId()).addValue("active", filter.active());
        params.addValue("query", filter.query() == null || filter.query().isBlank()
                ? null : "%" + filter.query().trim() + "%");
        return params;
    }

    private ProductPrice product(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ProductPrice(rs.getLong("id"), rs.getString("sku"), rs.getString("name"),
                rs.getString("product_type"), rs.getLong("price_revision"), rs.getBigDecimal("base_price"));
    }
}
