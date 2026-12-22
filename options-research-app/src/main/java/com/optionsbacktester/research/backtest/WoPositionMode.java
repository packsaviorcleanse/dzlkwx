// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.backtest;

public enum WoPositionMode {
    PUTS_ONLY,
    CALLS_ONLY,
    PUTS_AND_CALLS;

    public boolean includesPuts() {
        return this != CALLS_ONLY;
    }

    public boolean includesCalls() {
        return this != PUTS_ONLY;
    }
}
