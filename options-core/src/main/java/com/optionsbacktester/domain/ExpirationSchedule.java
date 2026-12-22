package com.optionsbacktester.domain;

import java.time.LocalDate;

@FunctionalInterface
public interface ExpirationSchedule {

    ExpirationCutoff cutoff(LocalDate nominalExpiration);
}
