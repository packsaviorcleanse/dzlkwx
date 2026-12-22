// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;

public record MarketSnapshot(
        Instant timestamp,
        String underlying,
        BigDecimal underlyingPrice,
        BigDecimal vix,
        EventRiskLevel eventRisk,
        List<OptionQuote> optionChain,
        MarketFrameMode mode,
        LocalTime sessionClose
) {
    public MarketSnapshot {
        Objects.requireNonNull(timestamp, "timestamp is required");
        Objects.requireNonNull(underlying, "underlying is required");
        Objects.requireNonNull(underlyingPrice, "underlyingPrice is required");
        Objects.requireNonNull(vix, "vix is required");
        Objects.requireNonNull(eventRisk, "eventRisk is required");
        optionChain = List.copyOf(Objects.requireNonNull(optionChain, "optionChain is required"));
        Objects.requireNonNull(mode, "mode is required");
        Objects.requireNonNull(sessionClose, "sessionClose is required");
    }

    public MarketSnapshot(
            Instant timestamp,
            String underlying,
            BigDecimal underlyingPrice,
            BigDecimal vix,
            EventRiskLevel eventRisk,
            List<OptionQuote> optionChain
    ) {
        this(timestamp, underlying, underlyingPrice, vix, eventRisk,
                optionChain, MarketFrameMode.NORMAL,
                CboeSessionCalendar.REGULAR_CLOSE);
    }

    public MarketSnapshot(
            Instant timestamp,
            String underlying,
            BigDecimal underlyingPrice,
            BigDecimal vix,
            EventRiskLevel eventRisk,
            List<OptionQuote> optionChain,
            MarketFrameMode mode
    ) {
        this(timestamp, underlying, underlyingPrice, vix, eventRisk,
                optionChain, mode, CboeSessionCalendar.REGULAR_CLOSE);
    }

    public boolean entriesAllowed() {
        return mode.entriesAllowed();
    }
}
