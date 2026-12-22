// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.thetadata;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;

@ConfigurationProperties("research.thetadata")
public record ThetaDataProperties(
        URI baseUrl,
        Path rawDirectory,
        String defaultUnderlying,
        int minimumDte,
        int maximumDte,
        int strikeRange,
        String right,
        String historicalInterval,
        LocalTime historicalStartTime,
        LocalTime historicalEndTime,
        int maximumImportCalendarDays,
        int maximumConcurrentRequests,
        int databaseBatchSize,
        boolean archiveRawResponses,
        Duration connectTimeout,
        Duration requestTimeout
) {
}
