// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.backtest;

import com.optionsbacktester.domain.OptionContract;

import java.math.BigDecimal;
import java.time.Instant;

public record BacktestTrade(
        String strategyId,
        Instant openedAt,
        Instant closedAt,
        OptionContract shortContract,
        OptionContract longContract,
        int quantity,
        BigDecimal entryCreditPerSpread,
        BigDecimal exitDebitPerSpread,
        BigDecimal grossPnl,
        BigDecimal commissions,
        BigDecimal slippage,
        BigDecimal netPnl,
        BacktestExitReason exitReason
) {
}
