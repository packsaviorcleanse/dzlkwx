// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

import java.math.BigDecimal;
import java.util.Objects;

public record TradeLeg(
        OrderAction action,
        OptionContract contract,
        BigDecimal referencePrice
) {
    public TradeLeg {
        Objects.requireNonNull(action, "action is required");
        Objects.requireNonNull(contract, "contract is required");
        Objects.requireNonNull(referencePrice, "referencePrice is required");
        if (referencePrice.signum() < 0) {
            throw new IllegalArgumentException("referencePrice cannot be negative");
        }
    }
}
