// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.backtest;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.optionsbacktester.backtest.BacktestReport;
import com.optionsbacktester.strategy.ErnPutMode;
import com.optionsbacktester.strategy.WoProfitTargetFillMode;

import java.math.BigDecimal;
import java.time.LocalDate;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record HistoricalBacktestResult(
        String underlying,
        HistoricalBacktestStrategy strategy,
        LocalDate requestedStartDate,
        LocalDate requestedEndDate,
        int tradingDays,
        int marketFrames,
        int optionQuoteRows,
        String marketDataSource,
        int invalidUnderlyingQuoteRows,
        int zeroDteQuoteRows,
        int estimatedExpirationTrades,
        long shortCandidateDays,
        Double woMaximumDeltaDeviation,
        Double woMaximumRelativeSpread,
        WoProfitTargetFillMode woProfitTargetFillMode,
        WoPositionMode woPositionMode,
        BigDecimal woCallMaximumAbsoluteProfitTargetSpread,
        Long woDeltaRejectedEntryFrames,
        Long woSpreadRejectedEntryFrames,
        Long woSpreadRejectedProfitTargetFrames,
        Long woAskOnlyRejectedInferredProfitTargetFrames,
        Long woExitOnlyRejectedProfitTargetFrames,
        Long woDirectAskProfitTargetFills,
        Long woInferredProfitTargetFills,
        Long woCallAbsoluteSpreadQualifiedProfitTargetFills,
        double maxRiskPerTradePercent,
        String capitalRequirementModel,
        Double nakedMarginStressPercent,
        Double nakedMarginFloorPercent,
        BigDecimal ernTargetPremium,
        Double ernTargetDelta,
        Double ernMaximumDelta,
        Double ernTargetIvToVixRatio,
        Double ernTargetNotionalLeverage,
        BigDecimal ernZeroDteTargetPremium,
        Double ernZeroDteTargetDelta,
        Double ernZeroDteMaximumDelta,
        Double ernZeroDteTargetIvToVixRatio,
        Double ernZeroDteTargetNotionalLeverage,
        ErnPutMode ernPutMode,
        BigDecimal ernOneDteMinimumCredit,
        BigDecimal ernZeroDteMinimumCredit,
        Double ernOneDteMinimumIvToVixRatio,
        Double ernZeroDteMinimumIvToVixRatio,
        Double ernOneDteStopLossPremiumMultiple,
        Integer ernOneDteStopLimitOffsetTicks,
        Double ernZeroDteStopLossPremiumMultiple,
        Integer ernZeroDteStopLimitOffsetTicks,
        Boolean ernOneDteSafetyEnabled,
        Boolean ernZeroDteSafetyEnabled,
        BigDecimal ernSpreadWidthPoints,
        BigDecimal ernMinimumNetCredit,
        BigDecimal optionTickSize,
        BacktestReport report
) {
}
