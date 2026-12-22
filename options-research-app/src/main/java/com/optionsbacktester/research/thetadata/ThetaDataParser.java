// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.thetadata;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

@Component
public final class ThetaDataParser {

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private final ObjectMapper objectMapper;

    public ThetaDataParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<ThetaOptionSnapshot> parse(
            String body,
            String requestedUnderlying
    ) {
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode rows = rows(root);
            List<ThetaOptionSnapshot> snapshots = new ArrayList<>(rows.size());
            for (JsonNode row : rows) {
                JsonNode contract = row.get("contract");
                JsonNode data = row.get("data");
                if (contract != null && contract.isObject()
                        && data != null && data.isArray()) {
                    for (JsonNode point : data) {
                        snapshots.add(parseRow(
                                contract, point, requestedUnderlying));
                    }
                } else {
                    snapshots.add(parseRow(
                            row, row, requestedUnderlying));
                }
            }
            return List.copyOf(snapshots);
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException(
                    "Cannot parse ThetaData response: " + exception.getMessage(),
                    exception
            );
        }
    }

    public Set<LocalDate> parseExpirations(
            String body,
            String requestedUnderlying
    ) {
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode rows = rows(root);
            Set<LocalDate> expirations = new TreeSet<>();
            for (JsonNode row : rows) {
                String symbol = requiredText(row, "symbol");
                if (requestedUnderlying.equalsIgnoreCase(symbol)) {
                    expirations.add(LocalDate.parse(
                            requiredText(row, "expiration")));
                }
            }
            return Set.copyOf(expirations);
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException(
                    "Cannot parse ThetaData expirations: "
                            + exception.getMessage(),
                    exception
            );
        }
    }

    private ThetaOptionSnapshot parseRow(
            JsonNode contract,
            JsonNode point,
            String requestedUnderlying
    ) {
        requiredText(contract, "symbol");
        LocalDate expiration = LocalDate.parse(
                requiredText(contract, "expiration"));
        double strike = requiredFiniteDouble(contract, "strike");
        String optionType = optionType(requiredText(contract, "right"));
        Instant timestamp = timestamp(point, "timestamp", true);
        return new ThetaOptionSnapshot(
                requestedUnderlying,
                timestamp,
                expiration,
                optionType,
                strike,
                optionalFiniteDouble(point, "bid"),
                optionalFiniteDouble(point, "ask"),
                optionalFiniteDouble(point, "delta"),
                optionalFiniteDouble(point, "theta"),
                optionalFiniteDouble(point, "vega"),
                optionalFiniteDouble(point, "rho"),
                optionalFiniteDouble(point, "implied_vol"),
                optionalText(point, "iv_error"),
                timestamp(point, "underlying_timestamp", false),
                optionalFiniteDouble(point, "underlying_price")
        );
    }

    private JsonNode rows(JsonNode root) {
        if (root != null && root.isArray()) {
            return root;
        }
        JsonNode response = root == null ? null : root.get("response");
        if (response != null && response.isArray()) {
            return response;
        }
        throw new IllegalArgumentException(
                "ThetaData response is not a JSON array"
        );
    }

    private String optionType(String value) {
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "p", "put" -> "PUT";
            case "c", "call" -> "CALL";
            default -> throw new IllegalArgumentException(
                    "Unknown ThetaData option right: " + value);
        };
    }

    private String requiredText(JsonNode row, String field) {
        String value = optionalText(row, field);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "ThetaData row is missing " + field);
        }
        return value;
    }

    private String optionalText(JsonNode row, String field) {
        JsonNode value = row.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private double requiredFiniteDouble(JsonNode row, String field) {
        Double value = optionalFiniteDouble(row, field);
        if (value == null) {
            throw new IllegalArgumentException(
                    "ThetaData row has no finite " + field);
        }
        return value;
    }

    private Double optionalFiniteDouble(JsonNode row, String field) {
        String value = optionalText(row, field);
        if (value == null || value.isBlank()
                || "null".equalsIgnoreCase(value)
                || "nan".equalsIgnoreCase(value)) {
            return null;
        }
        try {
            double parsed = Double.parseDouble(value);
            return Double.isFinite(parsed) ? parsed : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private Instant timestamp(JsonNode row, String field, boolean required) {
        String value = optionalText(row, field);
        if (value == null || value.isBlank()) {
            if (required) {
                throw new IllegalArgumentException(
                        "ThetaData row is missing " + field);
            }
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
            try {
                return OffsetDateTime.parse(value).toInstant();
            } catch (DateTimeParseException ignoredOffset) {
                try {
                    return LocalDateTime.parse(value)
                            .atZone(NEW_YORK)
                            .toInstant();
                } catch (DateTimeParseException invalid) {
                    throw new IllegalArgumentException(
                            "Invalid ThetaData " + field + ": " + value,
                            invalid
                    );
                }
            }
        }
    }
}
