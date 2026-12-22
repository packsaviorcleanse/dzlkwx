// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

public record PortfolioSnapshot(
        Instant timestamp,
        BigDecimal netLiquidation,
        BigDecimal availableFunds,
        BigDecimal initialMargin,
        BigDecimal maintenanceMargin,
        BigDecimal dailyPnl,
        BigDecimal monthlyPnl
) {
    public PortfolioSnapshot {
        Objects.requireNonNull(timestamp, "timestamp is required");
        Objects.requireNonNull(netLiquidation, "netLiquidation is required");
        Objects.requireNonNull(availableFunds, "availableFunds is required");
        Objects.requireNonNull(initialMargin, "initialMargin is required");
        Objects.requireNonNull(maintenanceMargin, "maintenanceMargin is required");
        Objects.requireNonNull(dailyPnl, "dailyPnl is required");
        Objects.requireNonNull(monthlyPnl, "monthlyPnl is required");
        if (netLiquidation.signum() <= 0) {
            throw new IllegalArgumentException("netLiquidation must be positive");
        }
    }
}
