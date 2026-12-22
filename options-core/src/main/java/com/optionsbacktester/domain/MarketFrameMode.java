// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

public enum MarketFrameMode {
    NORMAL(true),
    EXIT_ONLY(false);

    private final boolean entriesAllowed;

    MarketFrameMode(boolean entriesAllowed) {
        this.entriesAllowed = entriesAllowed;
    }

    public boolean entriesAllowed() {
        return entriesAllowed;
    }
}
