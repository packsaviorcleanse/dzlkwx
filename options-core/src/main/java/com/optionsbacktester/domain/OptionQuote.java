// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;

public record OptionQuote(
        OptionContract contract,
        Instant timestamp,
        BigDecimal bid,
        BigDecimal ask,
        BigDecimal delta,
        BigDecimal impliedVolatility,
        BigDecimal underlyingPrice,
        BigDecimal gamma,
        BigDecimal theta,
        BigDecimal vega,
        String greeksSource
) {
    public OptionQuote {
        Objects.requireNonNull(contract, "contract is required");
        Objects.requireNonNull(timestamp, "timestamp is required");
        Objects.requireNonNull(bid, "bid is required");
        Objects.requireNonNull(ask, "ask is required");
        Objects.requireNonNull(delta, "delta is required");
        Objects.requireNonNull(impliedVolatility, "impliedVolatility is required");
        Objects.requireNonNull(underlyingPrice, "underlyingPrice is required");
        Objects.requireNonNull(greeksSource, "greeksSource is required");
        if (bid.signum() < 0 || ask.signum() < 0 || ask.compareTo(bid) < 0) {
            throw new IllegalArgumentException("invalid bid/ask market");
        }
    }

    public OptionQuote(
            OptionContract contract,
            Instant timestamp,
            BigDecimal bid,
            BigDecimal ask,
            BigDecimal delta,
            BigDecimal impliedVolatility,
            BigDecimal underlyingPrice
    ) {
        this(
                contract,
                timestamp,
                bid,
                ask,
                delta,
                impliedVolatility,
                underlyingPrice,
                null,
                null,
                null,
                "UNSPECIFIED"
        );
    }

    public BigDecimal midpoint() {
        return bid.add(ask).divide(BigDecimal.valueOf(2), 4, RoundingMode.HALF_UP);
    }
}
