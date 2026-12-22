package com.optionsbacktester.research.thetadata;

import java.util.Locale;

public enum ThetaOptionRight {
    PUT("put", "theta_put_snapshot"),
    CALL("call", "theta_call_snapshot");

    private final String apiValue;
    private final String tableName;

    ThetaOptionRight(String apiValue, String tableName) {
        this.apiValue = apiValue;
        this.tableName = tableName;
    }

    public static ThetaOptionRight parse(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("option right is required");
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "put", "p" -> PUT;
            case "call", "c" -> CALL;
            default -> throw new IllegalArgumentException(
                    "right must be put or call");
        };
    }

    public String apiValue() {
        return apiValue;
    }

    String tableName() {
        return tableName;
    }
}
