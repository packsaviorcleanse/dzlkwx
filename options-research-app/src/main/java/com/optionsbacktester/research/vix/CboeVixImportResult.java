package com.optionsbacktester.research.vix;

import java.time.LocalDate;

public record CboeVixImportResult(
        String provider,
        String symbol,
        String granularity,
        LocalDate requestedStartDate,
        LocalDate requestedEndDate,
        LocalDate firstImportedDate,
        LocalDate lastImportedDate,
        int rowsParsed,
        int rowsSelected,
        long rowsStoredForRange,
        String rawFilePath,
        String sha256
) {
}
