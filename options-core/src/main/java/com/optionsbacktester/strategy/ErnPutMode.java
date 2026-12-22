// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.strategy;

public enum ErnPutMode {
    BOTH,
    ONE_DTE_ONLY,
    ZERO_DTE_ONLY;

    public boolean includesOneDte() {
        return this != ZERO_DTE_ONLY;
    }

    public boolean includesZeroDte() {
        return this != ONE_DTE_ONLY;
    }
}
