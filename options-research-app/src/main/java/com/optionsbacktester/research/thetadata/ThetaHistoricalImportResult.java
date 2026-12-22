// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.thetadata;

import java.time.LocalDate;
import java.util.List;

public record ThetaHistoricalImportResult(
        String provider,
        String underlying,
        String right,
        LocalDate startDate,
        LocalDate endDate,
        String interval,
        int requestedDays,
        int importedDays,
        int skippedWeekends,
        int skippedCompletedDays,
        int daysWithoutExpirations,
        int failedDays,
        int expirationRequests,
        long rowsStored,
        List<String> errors
) {
}
