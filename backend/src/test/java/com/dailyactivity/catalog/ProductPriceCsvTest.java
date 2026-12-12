package com.dailyactivity.catalog;

import com.dailyactivity.catalog.application.ProductPriceCsvService;
import com.dailyactivity.common.ApiException;
import com.dailyactivity.support.PrdDatabaseTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("商品价格 CSV 导出、预览与导入")
class ProductPriceCsvTest extends PrdDatabaseTest {
    private static final String HEADER = "formatVersion,productId,sku,productName,priceRevision,"
            + "priceType,tier,minQuantity,currentPrice,newPrice,action";
    @Autowired
    private ProductPriceCsvService prices;

    @Test
    @DisplayName("导出每个价格点一行并包含未配置的固定等级")
    void exportsPricePointsAndBlankFixedTiers() {
        ProductPriceCsvService.PriceCsvCount count = prices.count(seller(),
                new ProductPriceCsvService.FilterRequest(data.productSku(), null, "regular", null));
        assertThat(count.productCount()).isEqualTo(1);
        assertThat(count.rowCount()).isEqualTo(7);

        String csv = new String(prices.export(seller(),
                new ProductPriceCsvService.FilterRequest(data.productSku(), null, "regular", null)).content(),
                StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\ufeff")
                .contains("\"formatVersion\",\"productId\"")
                .contains("\"" + data.productId() + "\"")
                .contains("\"BASE\",\"\",\"\",\"100.00\",\"\",\"\"")
                .contains("\"FIXED\",\"V1\",\"\",\"90.00\",\"\",\"\"")
                .contains("\"FIXED\",\"V2\",\"\",\"\",\"\",\"\"");
    }

    @Test
    @DisplayName("预览和导入支持改价、补固定等级、新增数量档及删除数量档")
    void previewsAndImportsChanges() {
        long sellerId = data.sellerId();
        jdbc.update("INSERT INTO product_quantity_price(product_id,tier,min_quantity,unit_price,created_by_user_id,updated_by_user_id) "
                        + "VALUES(?,'V1',1,95.00,?,?)", data.productId(), sellerId, sellerId);
        jdbc.update("INSERT INTO product_quantity_price(product_id,tier,min_quantity,unit_price,created_by_user_id,updated_by_user_id) "
                        + "VALUES(?,'V1',10,85.00,?,?)", data.productId(), sellerId, sellerId);
        jdbc.update("INSERT INTO product_quantity_price(product_id,tier,min_quantity,unit_price,created_by_user_id,updated_by_user_id) "
                        + "VALUES(?,'V1',50,75.00,?,?)", data.productId(), sellerId, sellerId);
        assertThat(prices.count(seller(),
                new ProductPriceCsvService.FilterRequest(data.productSku(), null, "regular", null)).rowCount())
                .isEqualTo(10);

        String csv = csv(
                row("BASE", "", "", "100.00", "105.00", ""),
                row("FIXED", "V1", "", "90.00", "", ""),
                row("FIXED", "V2", "", "", "80.00", ""),
                row("QUANTITY", "V1", "1", "95.00", "99.00", ""),
                row("QUANTITY", "V1", "10", "85.00", "", ""),
                row("QUANTITY", "V1", "20", "", "65.00", ""),
                row("QUANTITY", "V1", "50", "75.00", "", "DELETE"));
        MockMultipartFile file = file(csv);

        ProductPriceCsvService.PriceCsvPreview preview = prices.preview(seller(), file);
        assertThat(preview.valid()).isTrue();
        assertThat(preview.productCount()).isEqualTo(1);
        assertThat(preview.added()).isEqualTo(2);
        assertThat(preview.updated()).isEqualTo(2);
        assertThat(preview.deleted()).isEqualTo(1);

        ProductPriceCsvService.PriceCsvImportResult result = prices.importCsv(seller(), file);
        assertThat(result.added()).isEqualTo(2);
        assertThat(result.updated()).isEqualTo(2);
        assertThat(result.deleted()).isEqualTo(1);

        assertThat(jdbc.queryForObject("SELECT base_price FROM product WHERE id=?", java.math.BigDecimal.class,
                data.productId())).isEqualByComparingTo("105.00");
        assertThat(jdbc.queryForObject("SELECT price_revision FROM product WHERE id=?", Long.class,
                data.productId())).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT price FROM product_tier_price WHERE product_id=? AND tier='V2'",
                java.math.BigDecimal.class, data.productId())).isEqualByComparingTo("80.00");
        assertThat(jdbc.queryForList("SELECT min_quantity FROM product_quantity_price WHERE product_id=? "
                        + "AND tier='V1' AND deleted=0 ORDER BY min_quantity", Integer.class, data.productId()))
                .containsExactly(1, 10, 20);
        assertThat(jdbc.queryForObject("SELECT unit_price FROM product_quantity_price WHERE product_id=? "
                + "AND tier='V1' AND min_quantity=1 AND deleted=0", java.math.BigDecimal.class,
                data.productId())).isEqualByComparingTo("99.00");
        assertThat(jdbc.queryForObject("SELECT unit_price FROM product_quantity_price WHERE product_id=? "
                + "AND tier='V1' AND min_quantity=20 AND deleted=0", java.math.BigDecimal.class,
                data.productId())).isEqualByComparingTo("65.00");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_quantity_price WHERE product_id=? "
                + "AND tier='V1' AND min_quantity=50 AND deleted<>0", Integer.class,
                data.productId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM merchant_event WHERE merchant_id=? "
                + "AND action='catalog.importProductPrices'", Integer.class, seller().merchantId()))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("过期 priceRevision 整批拒绝")
    void rejectsStaleRevisionForWholeBatch() {
        String csv = csv(row("BASE", "", "", "100.00", "105.00", ""));
        String stale = csv.replace(",0,BASE,", ",99,BASE,");
        MockMultipartFile file = file(stale);

        ProductPriceCsvService.PriceCsvPreview preview = prices.preview(seller(), file);
        assertThat(preview.valid()).isFalse();
        assertThat(preview.issues()).extracting(ProductPriceCsvService.Issue::code)
                .contains("PRICE_REVISION_CONFLICT");
        assertThatThrownBy(() -> prices.importCsv(seller(), file))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("PRICE_CSV_CONFLICT");
        assertThat(jdbc.queryForObject("SELECT base_price FROM product WHERE id=?", java.math.BigDecimal.class,
                data.productId())).isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("删除数量 1 档后不能留下从其他数量开始的阶梯")
    void validatesQuantityScheduleAfterDeletes() {
        long sellerId = data.sellerId();
        jdbc.update("INSERT INTO product_quantity_price(product_id,tier,min_quantity,unit_price,created_by_user_id,updated_by_user_id) "
                        + "VALUES(?,'V1',1,95.00,?,?)", data.productId(), sellerId, sellerId);
        jdbc.update("INSERT INTO product_quantity_price(product_id,tier,min_quantity,unit_price,created_by_user_id,updated_by_user_id) "
                        + "VALUES(?,'V1',10,85.00,?,?)", data.productId(), sellerId, sellerId);
        MockMultipartFile file = file(csv(
                row("QUANTITY", "V1", "1", "95.00", "", "DELETE"),
                row("QUANTITY", "V1", "10", "85.00", "", "")));

        ProductPriceCsvService.PriceCsvPreview preview = prices.preview(seller(), file);
        assertThat(preview.valid()).isFalse();
        assertThat(preview.issues()).extracting(ProductPriceCsvService.Issue::code)
                .contains("QUANTITY_SCHEDULE_MUST_START_AT_ONE");
        assertThatThrownBy(() -> prices.importCsv(seller(), file))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("INVALID_PRICE_CSV");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_quantity_price WHERE product_id=? AND deleted=0",
                Integer.class, data.productId())).isEqualTo(2);
    }

    private MockMultipartFile file(String csv) {
        return new MockMultipartFile("file", "product-prices.csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8));
    }

    private String csv(String... rows) {
        return String.join("\r\n", HEADER, String.join("\r\n", rows)) + "\r\n";
    }

    private String row(String priceType, String tier, String minQuantity, String currentPrice,
                       String newPrice, String action) {
        return String.join(",", "1", String.valueOf(data.productId()), data.productSku(),
                "Test Regular Product", "0", priceType, tier, minQuantity,
                currentPrice, newPrice, action);
    }
}
