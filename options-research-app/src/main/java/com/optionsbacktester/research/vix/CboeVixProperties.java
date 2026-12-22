// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.vix;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;

@ConfigurationProperties(prefix = "research.cboe-vix")
public record CboeVixProperties(
        URI sourceUrl,
        Path rawDirectory,
        int defaultYears,
        Duration connectTimeout,
        Duration requestTimeout
) {
    public CboeVixProperties {
        if (sourceUrl == null || !"https".equalsIgnoreCase(sourceUrl.getScheme())) {
            throw new IllegalArgumentException("Cboe VIX sourceUrl must use HTTPS");
        }
        if (rawDirectory == null) {
            throw new IllegalArgumentException("Cboe VIX rawDirectory is required");
        }
        if (defaultYears < 1 || defaultYears > 40) {
            throw new IllegalArgumentException("Cboe VIX defaultYears must be between 1 and 40");
        }
        if (!positive(connectTimeout) || !positive(requestTimeout)) {
            throw new IllegalArgumentException("Cboe VIX timeouts must be positive");
        }
    }

    private static boolean positive(Duration value) {
        return value != null && !value.isZero() && !value.isNegative();
    }
}
