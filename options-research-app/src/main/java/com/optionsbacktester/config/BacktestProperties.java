// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "options-backtester")
public record BacktestProperties(
        Risk risk,
        Dataset dataset
) {
    public record Risk(
            double maxRiskPerTradePercent,
            double maxDailyLossPercent,
            double maxMonthlyLossPercent,
            double minimumAvailableFundsPercent,
            double maxAvailableFundsPerTradePercent,
            int maximumContracts
    ) {
    }

    public record Dataset(
            String defaultUnderlying,
            double minimumCandidateDelta,
            double maximumCandidateDelta
    ) {
    }
}
