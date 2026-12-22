// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.thetadata;

import java.time.Instant;
import java.time.LocalDate;

public record ThetaOptionSnapshot(
        String underlying,
        Instant quoteTimestamp,
        LocalDate expiration,
        String optionType,
        double strike,
        Double bid,
        Double ask,
        Double delta,
        Double theta,
        Double vega,
        Double rho,
        Double impliedVolatility,
        String ivError,
        Instant underlyingTimestamp,
        Double underlyingPrice
) {
}
