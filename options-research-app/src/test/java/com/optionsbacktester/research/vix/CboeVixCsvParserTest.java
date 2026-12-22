// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.vix;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CboeVixCsvParserTest {

    private static final Instant IMPORTED_AT =
            Instant.parse("2026-07-31T12:00:00Z");

    @Test
    void parsesOfficialDailyOhlcFormat() {
        CboeVixCsvParser parser = new CboeVixCsvParser(
                Clock.fixed(IMPORTED_AT, ZoneOffset.UTC)
        );

        var prices = parser.parse("""
                DATE,OPEN,HIGH,LOW,CLOSE
                07/30/2026,15.100000,17.200000,14.900000,16.300000
                07/31/2026,16.300000,18.000000,16.000000,17.250000
                """);

        assertThat(prices).hasSize(2);
        assertThat(prices.get(0).priceDate()).hasToString("2026-07-30");
        assertThat(prices.get(0).open())
                .isEqualByComparingTo(new BigDecimal("15.100000"));
        assertThat(prices.get(0).close())
                .isEqualByComparingTo(new BigDecimal("16.300000"));
        assertThat(prices.get(0).importedAt()).isEqualTo(IMPORTED_AT);
    }

    @Test
    void rejectsUnexpectedHeader() {
        CboeVixCsvParser parser = new CboeVixCsvParser(
                Clock.fixed(IMPORTED_AT, ZoneOffset.UTC)
        );

        assertThatThrownBy(() -> parser.parse("DATE,CLOSE\n07/31/2026,17.25"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("header");
    }

    @Test
    void preservesLegacyProviderOhlcAnomalies() {
        CboeVixCsvParser parser = new CboeVixCsvParser(
                Clock.fixed(IMPORTED_AT, ZoneOffset.UTC)
        );

        var prices = parser.parse("""
                DATE,OPEN,HIGH,LOW,CLOSE
                07/31/2026,16.00,15.00,14.00,17.00
                """);

        assertThat(prices).singleElement().satisfies(price -> {
            assertThat(price.open()).isEqualByComparingTo("16.00");
            assertThat(price.high()).isEqualByComparingTo("15.00");
            assertThat(price.close()).isEqualByComparingTo("17.00");
        });
    }
}
