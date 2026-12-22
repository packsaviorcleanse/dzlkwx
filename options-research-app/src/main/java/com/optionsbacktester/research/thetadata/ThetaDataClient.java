// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.thetadata;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;

@Component
public final class ThetaDataClient {

    public static final String HISTORY_ENDPOINT =
            "/option/history/greeks/first_order";
    public static final String EXPIRATIONS_ENDPOINT =
            "/option/list/expirations";

    private final ThetaDataProperties properties;
    private final HttpClient httpClient;

    @Autowired
    public ThetaDataClient(ThetaDataProperties properties) {
        this(properties, HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build());
    }

    ThetaDataClient(ThetaDataProperties properties, HttpClient httpClient) {
        this.properties = properties;
        this.httpClient = httpClient;
    }

    public String fetchExpirations(String underlying) {
        URI uri = URI.create(stripTrailingSlash(properties.baseUrl().toString())
                + EXPIRATIONS_ENDPOINT
                + "?symbol=" + encode(underlying)
                + "&format=json");
        return get(uri);
    }

    public String fetchHistoricalFirstOrderGreeks(
            String underlying,
            LocalDate tradingDate,
            LocalDate expiration,
            LocalTime startTime,
            LocalTime endTime,
            String interval,
            int strikeRange,
            String right
    ) {
        String query = "symbol=" + encode(underlying)
                + "&expiration=" + expiration
                + "&right=" + encode(right)
                + "&date=" + tradingDate
                + "&start_time=" + startTime
                + "&end_time=" + endTime
                + "&interval=" + encode(interval)
                + "&strike_range=" + strikeRange
                + "&format=json";
        URI uri = URI.create(stripTrailingSlash(properties.baseUrl().toString())
                + HISTORY_ENDPOINT + "?" + query);
        return get(uri);
    }

    private String get(URI uri) {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(properties.requestTimeout())
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (response.statusCode() != 200) {
                throw new IllegalStateException(
                        "ThetaData returned HTTP " + response.statusCode()
                                + ": " + compact(response.body())
                );
            }
            if (response.body() == null || response.body().isBlank()) {
                throw new IllegalStateException(
                        "ThetaData returned an empty response"
                );
            }
            return response.body();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "Interrupted while requesting ThetaData", exception);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Cannot reach Theta Terminal at " + properties.baseUrl()
                            + ". Start Theta Terminal and sign in first: "
                            + exception.getMessage(),
                    exception
            );
        }
    }

    public boolean terminalReachable() {
        HttpRequest request = HttpRequest.newBuilder(properties.baseUrl())
                .timeout(properties.connectTimeout())
                .GET()
                .build();
        try {
            httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            return true;
        } catch (IOException exception) {
            return false;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String stripTrailingSlash(String value) {
        return value.endsWith("/")
                ? value.substring(0, value.length() - 1)
                : value;
    }

    private String compact(String body) {
        if (body == null) {
            return "";
        }
        String value = body.replaceAll("\\s+", " ").trim();
        return value.length() <= 300 ? value : value.substring(0, 300);
    }
}
