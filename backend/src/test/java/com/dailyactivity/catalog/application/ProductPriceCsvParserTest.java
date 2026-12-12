package com.dailyactivity.catalog.application;

import com.dailyactivity.common.ApiException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductPriceCsvParserTest {
    private final ProductPriceCsvParser parser = new ProductPriceCsvParser();

    @Test
    void parsesQuotedCommasEscapedQuotesAndEmbeddedNewlines() {
        String csv = "\ufeff"
                + "formatVersion,productId,sku,productName,priceRevision,priceType,tier,"
                + "minQuantity,currentPrice,newPrice,action\r\n"
                + "1,7,SKU-7,\"Name, with \"\"quotes\"\"\nand line\",3,BASE,,,100.00,105.00,\r\n";
        var rows = parser.parse(csv.getBytes(StandardCharsets.UTF_8));
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).value("productName")).isEqualTo("Name, with \"quotes\"\nand line");
        assertThat(rows.get(0).value("productId")).isEqualTo("7");
        assertThat(rows.get(0).value("newPrice")).isEqualTo("105.00");
    }

    @Test
    void rejectsMissingRequiredHeader() {
        String csv = "formatVersion,productId,sku\r\n1,7,SKU-7\r\n";
        assertThatThrownBy(() -> parser.parse(csv.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("INVALID_PRICE_CSV");
    }
}
