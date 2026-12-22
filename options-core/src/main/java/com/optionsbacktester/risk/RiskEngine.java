// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.risk;

import com.optionsbacktester.domain.EventRiskLevel;
import com.optionsbacktester.domain.PortfolioSnapshot;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

public final class RiskEngine {

    public RiskAssessment assessDefinedRiskTrade(
            PortfolioSnapshot portfolio,
            EventRiskLevel eventRisk,
            BigDecimal maximumLossPerSpread,
            RiskPolicy policy
    ) {
        return assessCapitalRequirement(
                portfolio,
                eventRisk,
                maximumLossPerSpread,
                policy,
                "Maximum loss",
                "spread"
        );
    }

    /**
     * Sizes an experimental naked option using estimated margin as the capital
     * requirement. This is not a broker margin calculation.
     */
    public RiskAssessment assessEstimatedMarginTrade(
            PortfolioSnapshot portfolio,
            EventRiskLevel eventRisk,
            BigDecimal estimatedMarginPerContract,
            RiskPolicy policy
    ) {
        return assessCapitalRequirement(
                portfolio,
                eventRisk,
                estimatedMarginPerContract,
                policy,
                "Estimated margin",
                "contract"
        );
    }

    private RiskAssessment assessCapitalRequirement(
            PortfolioSnapshot portfolio,
            EventRiskLevel eventRisk,
            BigDecimal capitalRequirementPerUnit,
            RiskPolicy policy,
            String requirementLabel,
            String unitLabel
    ) {
        BigDecimal riskBudget = percentOf(portfolio.netLiquidation(), policy.maxRiskPerTradePercent());

        if (eventRisk.blocksNewPositions()) {
            return RiskAssessment.blocked(riskBudget, "New positions are blocked by event risk");
        }
        if (capitalRequirementPerUnit.signum() <= 0) {
            return RiskAssessment.blocked(
                    riskBudget,
                    requirementLabel + " must be positive"
            );
        }

        BigDecimal minimumAvailable = percentOf(
                portfolio.netLiquidation(),
                policy.minimumAvailableFundsPercent()
        );
        if (portfolio.availableFunds().compareTo(minimumAvailable) < 0) {
            return RiskAssessment.blocked(riskBudget, "Available funds are below the safety reserve");
        }

        BigDecimal dailyLossLimit = percentOf(portfolio.netLiquidation(), policy.maxDailyLossPercent()).negate();
        if (portfolio.dailyPnl().compareTo(dailyLossLimit) <= 0) {
            return RiskAssessment.blocked(riskBudget, "Daily loss limit reached");
        }

        BigDecimal monthlyLossLimit = percentOf(portfolio.netLiquidation(), policy.maxMonthlyLossPercent()).negate();
        if (portfolio.monthlyPnl().compareTo(monthlyLossLimit) <= 0) {
            return RiskAssessment.blocked(riskBudget, "Monthly loss limit reached");
        }

        int riskBudgetQuantity = riskBudget
                .divide(capitalRequirementPerUnit, 0, RoundingMode.FLOOR)
                .intValueExact();
        BigDecimal availableFundsBudget = percentOf(
                portfolio.availableFunds(),
                policy.maxAvailableFundsPerTradePercent()
        );
        int availableFundsQuantity = availableFundsBudget
                .divide(capitalRequirementPerUnit, 0, RoundingMode.FLOOR)
                .intValueExact();
        int quantity = Math.min(
                policy.maximumContracts(),
                Math.min(riskBudgetQuantity, availableFundsQuantity)
        );
        if (quantity < 1) {
            return RiskAssessment.blocked(
                    riskBudget,
                    "Risk or available-funds budget is too small for one " + unitLabel
            );
        }

        return new RiskAssessment(true, quantity, riskBudget, List.of());
    }

    private static BigDecimal percentOf(BigDecimal value, double percent) {
        return value
                .multiply(BigDecimal.valueOf(percent))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
    }
}
