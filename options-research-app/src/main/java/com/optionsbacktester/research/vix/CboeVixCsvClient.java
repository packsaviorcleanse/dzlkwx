// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.vix;

import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Locale;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

@Component
public final class CboeVixCsvClient {

    private final CboeVixProperties properties;
    private final HttpClient httpClient;

    @Autowired
    public CboeVixCsvClient(CboeVixProperties properties) {
        this(
                properties,
                createHttpClient(properties)
        );
    }

    CboeVixCsvClient(
            CboeVixProperties properties,
            HttpClient httpClient
    ) {
        this.properties = properties;
        this.httpClient = httpClient;
    }

    public String download() {
        HttpRequest request = HttpRequest.newBuilder(properties.sourceUrl())
                .timeout(properties.requestTimeout())
                .header("Accept", "text/csv")
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (response.statusCode() != 200) {
                throw new IllegalStateException(
                        "Cboe returned HTTP " + response.statusCode()
                );
            }
            if (response.body() == null || response.body().isBlank()) {
                throw new IllegalStateException("Cboe returned an empty VIX file");
            }
            return response.body();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "Interrupted while downloading Cboe VIX history",
                    exception
            );
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Cannot download Cboe VIX history: " + exception.getMessage(),
                    exception
            );
        }
    }

    private static HttpClient createHttpClient(
            CboeVixProperties properties
    ) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout());
        if (System.getProperty("os.name", "")
                .toLowerCase(Locale.ROOT).contains("windows")) {
            try {
                builder.sslContext(windowsRootSslContext());
            } catch (IllegalStateException exception) {
                // Importing VIX should not prevent the whole research runtime
                // from starting when the Windows certificate store is locked.
                LoggerFactory.getLogger(CboeVixCsvClient.class).warn(
                        "Windows TLS trust store is unavailable; using the "
                                + "Java default trust store: {}",
                        exception.getMessage()
                );
            }
        }
        return builder.build();
    }

    private static SSLContext windowsRootSslContext() {
        try {
            KeyStore roots = KeyStore.getInstance("Windows-ROOT");
            roots.load(null, null);
            TrustManagerFactory trustManagers = TrustManagerFactory.getInstance(
                    TrustManagerFactory.getDefaultAlgorithm()
            );
            trustManagers.init(roots);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, trustManagers.getTrustManagers(), null);
            return context;
        } catch (GeneralSecurityException | IOException exception) {
            throw new IllegalStateException(
                    "Cannot initialize the Windows TLS trust store",
                    exception
            );
        }
    }
}
