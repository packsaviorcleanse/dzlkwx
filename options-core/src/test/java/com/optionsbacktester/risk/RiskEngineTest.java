// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.risk;

import com.optionsbacktester.domain.EventRiskLevel;
import com.optionsbacktester.domain.PortfolioSnapshot;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class RiskEngineTest {

    private final RiskEngine engine = new RiskEngine();
    private final RiskPolicy policy = new RiskPolicy(0.5, 1.0, 3.0, 40.0);

    @Test
    void sizesDefinedRiskTradeFromNetLiquidation() {
        RiskAssessment result = engine.assessDefinedRiskTrade(
                portfolio("100000", "60000", "0", "0"),
                EventRiskLevel.NORMAL,
                new BigDecimal("470"),
                policy
        );

        assertThat(result.allowed()).isTrue();
        assertThat(result.maximumQuantity()).isEqualTo(1);
        assertThat(result.riskBudgetUsd()).isEqualByComparingTo("500.00");
    }

    @Test
    void blocksNewTradesDuringCriticalEvent() {
        RiskAssessment result = engine.assessDefinedRiskTrade(
                portfolio("100000", "60000", "0", "0"),
                EventRiskLevel.BLOCKED,
                new BigDecimal("470"),
                policy
        );

        assertThat(result.allowed()).isFalse();
        assertThat(result.reasons()).containsExactly("New positions are blocked by event risk");
    }

    @Test
    void blocksAfterDailyLossLimit() {
        RiskAssessment result = engine.assessDefinedRiskTrade(
                portfolio("100000", "60000", "-1000", "0"),
                EventRiskLevel.NORMAL,
                new BigDecimal("470"),
                policy
        );

        assertThat(result.allowed()).isFalse();
        assertThat(result.reasons()).containsExactly("Daily loss limit reached");
    }

    @Test
    void capsSizingAtTheConfiguredMaximumContracts() {
        RiskAssessment result = engine.assessDefinedRiskTrade(
                portfolio("100000", "60000", "0", "0"),
                EventRiskLevel.NORMAL,
                new BigDecimal("100"),
                new RiskPolicy(10, 1, 3, 40, 100, 3)
        );

        assertThat(result.allowed()).isTrue();
        assertThat(result.maximumQuantity()).isEqualTo(3);
    }

    @Test
    void blocksWhenTheAvailableFundsAllocationCannotCoverOneSpread() {
        RiskAssessment result = engine.assessDefinedRiskTrade(
                portfolio("100000", "1000", "0", "0"),
                EventRiskLevel.NORMAL,
                new BigDecimal("470"),
                new RiskPolicy(10, 1, 3, 0, 10, 10)
        );

        assertThat(result.allowed()).isFalse();
        assertThat(result.reasons())
                .containsExactly("Risk or available-funds budget is too small for one spread");
    }

    private PortfolioSnapshot portfolio(
            String netLiquidation,
            String availableFunds,
            String dailyPnl,
            String monthlyPnl
    ) {
        return new PortfolioSnapshot(
                Instant.parse("2026-07-24T15:00:00Z"),
                new BigDecimal(netLiquidation),
                new BigDecimal(availableFunds),
                new BigDecimal("10000"),
                new BigDecimal("8000"),
                new BigDecimal(dailyPnl),
                new BigDecimal(monthlyPnl)
        );
    }
}
