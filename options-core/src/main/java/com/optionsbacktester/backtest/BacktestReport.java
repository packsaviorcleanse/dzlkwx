// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.backtest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record BacktestReport(
        Instant startedAt,
        Instant endedAt,
        BigDecimal initialCapital,
        BigDecimal endingCapital,
        BigDecimal netPnl,
        double totalReturnPercent,
        double annualizedReturnPercent,
        double maximumDrawdownPercent,
        int trades,
        int winners,
        int losers,
        double winRatePercent,
        Double profitFactor,
        BigDecimal totalCommissions,
        BigDecimal totalSlippage,
        List<BacktestTrade> tradeLog,
        List<EquityPoint> equityCurve,
        List<String> warnings
) {
    public BacktestReport {
        tradeLog = List.copyOf(tradeLog);
        equityCurve = List.copyOf(equityCurve);
        warnings = List.copyOf(warnings);
    }
}
