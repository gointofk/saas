package com.dailyactivity.catalog.domain.port;

import java.math.BigDecimal;
import java.util.List;

public interface ProductPriceCsvRepository {
    List<ProductPrice> products(long merchantId, Filter filter, int limit);

    long productCount(long merchantId, Filter filter);

    long quantityPriceCount(long merchantId, Filter filter);

    List<ProductPrice> productsByIds(long merchantId, List<Long> productIds);

    List<ProductPrice> lockProducts(long merchantId, List<Long> productIds);

    List<FixedPrice> fixedPrices(long merchantId, List<Long> productIds);

    List<QuantityPrice> quantityPrices(long merchantId, List<Long> productIds);

    void updateBasePrice(long merchantId, long productId, BigDecimal price, long actorId);

    void updateFixedPrice(long merchantId, long productId, String tier, BigDecimal price, long actorId);

    void insertFixedPrice(long merchantId, long productId, String tier, BigDecimal price, long actorId);

    void deleteFixedPrice(long merchantId, long productId, String tier);

    void updateQuantityPrice(long merchantId, long productId, String tier, int minQuantity, BigDecimal price, long actorId);

    void insertQuantityPrice(long merchantId, long productId, String tier, int minQuantity, BigDecimal price, long actorId);

    void deleteQuantityPrice(long merchantId, long productId, String tier, int minQuantity, long actorId);

    void markPricesChanged(long merchantId, List<Long> productIds, long actorId);

    record Filter(String query, Long categoryId, String productType, Boolean active) {
    }

    record ProductPrice(long id, String sku, String name, String productType, long priceRevision,
                        BigDecimal basePrice) {
    }

    record FixedPrice(long productId, String tier, BigDecimal price) {
    }

    record QuantityPrice(long productId, String tier, int minQuantity, BigDecimal price) {
    }
}
