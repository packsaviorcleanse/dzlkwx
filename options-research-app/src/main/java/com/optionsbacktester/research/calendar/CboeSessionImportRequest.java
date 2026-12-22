package com.optionsbacktester.research.calendar;

import java.time.LocalDate;

public record CboeSessionImportRequest(
        LocalDate startDate,
        LocalDate endDate
) {
}
