// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.risk;

public record RiskPolicy(
        double maxRiskPerTradePercent,
        double maxDailyLossPercent,
        double maxMonthlyLossPercent,
        double minimumAvailableFundsPercent,
        double maxAvailableFundsPerTradePercent,
        int maximumContracts
) {
    public RiskPolicy(
            double maxRiskPerTradePercent,
            double maxDailyLossPercent,
            double maxMonthlyLossPercent,
            double minimumAvailableFundsPercent
    ) {
        this(
                maxRiskPerTradePercent,
                maxDailyLossPercent,
                maxMonthlyLossPercent,
                minimumAvailableFundsPercent,
                10.0,
                10
        );
    }

    public RiskPolicy {
        requirePercent(maxRiskPerTradePercent, "maxRiskPerTradePercent");
        requirePercent(maxDailyLossPercent, "maxDailyLossPercent");
        requirePercent(maxMonthlyLossPercent, "maxMonthlyLossPercent");
        requirePercent(minimumAvailableFundsPercent, "minimumAvailableFundsPercent");
        requirePercent(maxAvailableFundsPerTradePercent, "maxAvailableFundsPerTradePercent");
        if (maximumContracts < 1) {
            throw new IllegalArgumentException("maximumContracts must be positive");
        }
    }

    private static void requirePercent(double value, String field) {
        if (!Double.isFinite(value) || value < 0 || value > 100) {
            throw new IllegalArgumentException(field + " must be between 0 and 100");
        }
    }
}
