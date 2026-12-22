package com.optionsbacktester.domain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Objects;

/**
 * Effective trading-session cutoff for an option's nominal expiration date.
 */
public record ExpirationCutoff(
        LocalDate sessionDate,
        LocalTime close
) {
    public ExpirationCutoff {
        Objects.requireNonNull(sessionDate, "sessionDate is required");
        Objects.requireNonNull(close, "close is required");
    }
}
