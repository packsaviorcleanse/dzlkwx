package com.optionsbacktester.research.thetadata;

import java.time.LocalDate;
import java.time.LocalTime;

public record ThetaHistoricalImportRequest(
        LocalDate startDate,
        LocalDate endDate,
        String underlying,
        LocalTime startTime,
        LocalTime endTime,
        Integer strikeRange,
        String right,
        Boolean force
) {
    public boolean forceRequested() {
        return Boolean.TRUE.equals(force);
    }
}
