// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.backtest;

public record HistoricalBacktestDataset(
        int frameCount,
        int tradingDays,
        int quoteRows,
        long shortCandidateDays,
        int invalidUnderlyingQuoteRows,
        int zeroDteQuoteRows
) {
}
