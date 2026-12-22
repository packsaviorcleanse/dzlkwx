// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research;

import java.util.List;

public record ResearchStorageStatus(
        DatabaseStatus database,
        OptionDataStatus optionData,
        VixDataStatus vixData,
        SessionDataStatus sessionData
) {
    public record DatabaseStatus(
            String path,
            boolean exists,
            long sizeBytes,
            double sizeGiB
    ) {
    }

    public record OptionDataStatus(
            String provider,
            String granularity,
            long estimatedStoredRows,
            String firstTradingDate,
            String lastTradingDate,
            String lastCompletedImportAt,
            ImportRunStatus imports,
            List<UnderlyingCoverage> underlyings
    ) {
    }

    public record ImportRunStatus(
            long coveredUnderlyingDays,
            long failedRuns,
            long runningRuns
    ) {
    }

    public record UnderlyingCoverage(
            String symbol,
            long estimatedStoredRows,
            long coveredTradingDays,
            String firstTradingDate,
            String lastTradingDate,
            String lastCompletedImportAt
    ) {
    }

    public record VixDataStatus(
            String provider,
            String symbol,
            String granularity,
            long prices,
            String firstDate,
            String lastDate
    ) {
    }

    public record SessionDataStatus(
            String provider,
            String product,
            String granularity,
            long dates,
            String firstDate,
            String lastDate,
            String ruleset,
            String lastImportedAt
    ) {
    }
}
