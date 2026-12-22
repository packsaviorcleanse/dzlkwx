// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.backtest;

public enum BacktestExitReason {
    PROFIT_TARGET,
    STOP_LOSS,
    ROLL_TRIGGER,
    EXPIRATION_WINDOW,
    EXPIRATION,
    ESTIMATED_EXPIRATION,
    END_OF_DATA
}
