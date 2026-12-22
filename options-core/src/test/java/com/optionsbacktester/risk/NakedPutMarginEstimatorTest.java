// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.risk;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class NakedPutMarginEstimatorTest {

    private final NakedPutMarginEstimator estimator =
            new NakedPutMarginEstimator();

    @Test
    void appliesTheDocumentedStressFormula() {
        BigDecimal margin = estimator.estimatePerContract(
                new BigDecimal("600"),
                new BigDecimal("580"),
                new BigDecimal("0.50"),
                100,
                20,
                10
        );

        assertThat(margin).isEqualByComparingTo("10050.00");
    }

    @Test
    void appliesTheStrikeFloorWhenItIsLarger() {
        BigDecimal margin = estimator.estimatePerContract(
                new BigDecimal("600"),
                new BigDecimal("500"),
                new BigDecimal("0.25"),
                100,
                20,
                10
        );

        assertThat(margin).isEqualByComparingTo("5025.00");
    }
}
