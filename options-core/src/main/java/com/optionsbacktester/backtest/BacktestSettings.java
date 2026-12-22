// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.backtest;

import java.math.BigDecimal;
import java.util.Objects;

public record BacktestSettings(
        BigDecimal initialCapital,
        BigDecimal commissionPerContractPerLeg,
        BigDecimal slippagePerContractPerLeg,
        double simulatedAvailableFundsPercent
) {
    public BacktestSettings(
            BigDecimal initialCapital,
            BigDecimal commissionPerContractPerLeg,
            double simulatedAvailableFundsPercent
    ) {
        this(initialCapital, commissionPerContractPerLeg,
                BigDecimal.ZERO, simulatedAvailableFundsPercent);
    }

    public BacktestSettings {
        Objects.requireNonNull(initialCapital, "initialCapital is required");
        Objects.requireNonNull(commissionPerContractPerLeg, "commission is required");
        Objects.requireNonNull(slippagePerContractPerLeg, "slippage is required");
        if (initialCapital.signum() <= 0) {
            throw new IllegalArgumentException("initialCapital must be positive");
        }
        if (commissionPerContractPerLeg.signum() < 0) {
            throw new IllegalArgumentException("commission cannot be negative");
        }
        if (slippagePerContractPerLeg.signum() < 0) {
            throw new IllegalArgumentException("slippage cannot be negative");
        }
        if (!Double.isFinite(simulatedAvailableFundsPercent)
                || simulatedAvailableFundsPercent < 0
                || simulatedAvailableFundsPercent > 100) {
            throw new IllegalArgumentException(
                    "simulatedAvailableFundsPercent must be between 0 and 100"
            );
        }
    }
}
