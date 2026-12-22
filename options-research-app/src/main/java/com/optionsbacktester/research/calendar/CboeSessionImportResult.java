// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.calendar;

import java.time.LocalDate;

public record CboeSessionImportResult(
        String provider,
        String product,
        String granularity,
        String ruleset,
        LocalDate requestedStartDate,
        LocalDate requestedEndDate,
        LocalDate storedStartDate,
        LocalDate storedEndDate,
        int rowsImported,
        long rowsStoredForRange,
        String rawFilePath,
        String sha256,
        String sourceUrl
) {
}
