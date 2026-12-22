// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

public enum PositionDecisionReason {
    PROFIT_TARGET,
    STOP_LOSS,
    ROLL_TRIGGER,
    EXPIRATION_WINDOW,
    NO_EXIT_TRIGGER,
    MISSING_QUOTES
}
