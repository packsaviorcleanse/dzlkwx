// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.backtest;

import java.math.BigDecimal;
import java.time.Instant;

public record EquityPoint(
        Instant timestamp,
        BigDecimal equity,
        BigDecimal lowestEquityDuringOperation,
        Instant lowestEquityTimestamp
) {
    public EquityPoint(Instant timestamp, BigDecimal equity) {
        this(timestamp, equity, null, null);
    }
}
