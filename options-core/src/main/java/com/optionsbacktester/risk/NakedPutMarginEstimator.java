// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.risk;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Experimental approximation for the initial margin of a naked short put.
 *
 * <p>This is deliberately not a broker Portfolio Margin replica. It applies a
 * Reg-T-like stress formula:
 *
 * <pre>
 * premium + max(stress% * underlying - OTM amount, floor% * strike)
 * </pre>
 *
 * multiplied by the contract multiplier. A broker can require materially more
 * margin, especially under Portfolio Margin, concentration or volatility
 * stress. It must not be treated as an executable margin quote.
 */
public final class NakedPutMarginEstimator {

    public BigDecimal estimatePerContract(
            BigDecimal underlyingPrice,
            BigDecimal strike,
            BigDecimal optionCredit,
            int multiplier,
            double stressPercent,
            double floorPercent
    ) {
        requirePositive(underlyingPrice, "underlyingPrice");
        requirePositive(strike, "strike");
        if (optionCredit == null || optionCredit.signum() < 0) {
            throw new IllegalArgumentException("optionCredit cannot be negative");
        }
        if (multiplier <= 0) {
            throw new IllegalArgumentException("multiplier must be positive");
        }
        requirePercent(stressPercent, "stressPercent");
        requirePercent(floorPercent, "floorPercent");

        BigDecimal outOfTheMoneyAmount = underlyingPrice
                .subtract(strike)
                .max(BigDecimal.ZERO);
        BigDecimal stressRequirement = percentOf(
                underlyingPrice,
                stressPercent
        ).subtract(outOfTheMoneyAmount);
        BigDecimal floorRequirement = percentOf(strike, floorPercent);
        BigDecimal perShareRequirement = optionCredit.add(
                stressRequirement.max(floorRequirement)
        );
        return perShareRequirement
                .multiply(BigDecimal.valueOf(multiplier))
                .setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal percentOf(BigDecimal value, double percent) {
        return value.multiply(BigDecimal.valueOf(percent))
                .divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP);
    }

    private static void requirePositive(BigDecimal value, String field) {
        if (value == null || value.signum() <= 0) {
            throw new IllegalArgumentException(field + " must be positive");
        }
    }

    private static void requirePercent(double value, String field) {
        if (!Double.isFinite(value) || value <= 0 || value > 100) {
            throw new IllegalArgumentException(
                    field + " must be greater than 0 and at most 100"
            );
        }
    }
}
