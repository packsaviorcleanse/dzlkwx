// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.calendar;

import java.time.LocalDate;
import java.time.LocalTime;

public record CboeOptionSession(
        LocalDate date,
        CboeSessionStatus status,
        LocalTime open,
        LocalTime close
) {
    public boolean isOpen() {
        return status != CboeSessionStatus.CLOSED;
    }
}
