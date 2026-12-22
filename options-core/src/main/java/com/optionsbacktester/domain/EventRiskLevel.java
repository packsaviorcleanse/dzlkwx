// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

public enum EventRiskLevel {
    NORMAL,
    CAUTION,
    BLOCKED,
    EMERGENCY;

    public boolean blocksNewPositions() {
        return this == BLOCKED || this == EMERGENCY;
    }
}
