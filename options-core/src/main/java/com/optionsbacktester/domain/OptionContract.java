// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

public record OptionContract(
        String symbol,
        String tradingClass,
        LocalDate expiration,
        BigDecimal strike,
        OptionType type,
        int multiplier
) {
    public OptionContract {
        Objects.requireNonNull(symbol, "symbol is required");
        Objects.requireNonNull(tradingClass, "tradingClass is required");
        Objects.requireNonNull(expiration, "expiration is required");
        Objects.requireNonNull(strike, "strike is required");
        Objects.requireNonNull(type, "type is required");
        if (symbol.isBlank() || tradingClass.isBlank()) {
            throw new IllegalArgumentException("symbol and tradingClass cannot be blank");
        }
        if (strike.signum() <= 0 || multiplier <= 0) {
            throw new IllegalArgumentException("strike and multiplier must be positive");
        }
    }
}
