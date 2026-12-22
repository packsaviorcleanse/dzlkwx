// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.backtest;

import com.optionsbacktester.strategy.ErnPutMode;
import com.optionsbacktester.strategy.WoProfitTargetFillMode;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record HistoricalBacktestRequest(
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        String underlying,
        HistoricalBacktestStrategy strategy,
        @NotNull @DecimalMin("0.01") BigDecimal initialCapital,
        @NotNull @DecimalMin("0.00") BigDecimal commissionPerContractPerLeg,
        @Min(0) @Max(100) int simulatedAvailableFundsPercent,
        @DecimalMin("0.01") @DecimalMax("100.00") Double maxRiskPerTradePercent,
        @DecimalMin("0.01") @DecimalMax("100.00") Double maxAvailableFundsPerTradePercent,
        @Min(1) Integer maximumContracts,
        @DecimalMin("0.01") @DecimalMax("100.00") Double nakedMarginStressPercent,
        @DecimalMin("0.01") @DecimalMax("100.00") Double nakedMarginFloorPercent,
        @DecimalMin("0.0001") BigDecimal ernTargetPremium,
        @DecimalMin("0.0001") @DecimalMax("1.0000") Double ernTargetDelta,
        @DecimalMin("0.0001") @DecimalMax("1.0000") Double ernMaximumDelta,
        @DecimalMin("0.01") Double ernTargetIvToVixRatio,
        @DecimalMin("0.01") Double ernTargetNotionalLeverage,
        @DecimalMin("0.00") BigDecimal slippagePerContractPerLeg,
        @DecimalMin("0.0001") BigDecimal ernZeroDteTargetPremium,
        @DecimalMin("0.0001") @DecimalMax("1.0000") Double ernZeroDteTargetDelta,
        @DecimalMin("0.0001") @DecimalMax("1.0000") Double ernZeroDteMaximumDelta,
        @DecimalMin("0.01") Double ernZeroDteTargetIvToVixRatio,
        @DecimalMin("0.01") Double ernZeroDteTargetNotionalLeverage,
        ErnPutMode ernPutMode,
        @DecimalMin("0.00") BigDecimal ernOneDteMinimumCredit,
        @DecimalMin("0.00") BigDecimal ernZeroDteMinimumCredit,
        @DecimalMin("0.00") Double ernOneDteMinimumIvToVixRatio,
        @DecimalMin("0.00") Double ernZeroDteMinimumIvToVixRatio,
        @DecimalMin("0.01") Double ernOneDteStopLossPremiumMultiple,
        @Min(1) @Max(20) Integer ernOneDteStopLimitOffsetTicks,
        @DecimalMin("0.01") Double ernZeroDteStopLossPremiumMultiple,
        @Min(1) @Max(20) Integer ernZeroDteStopLimitOffsetTicks,
        Boolean ernOneDteSafetyEnabled,
        Boolean ernZeroDteSafetyEnabled,
        @DecimalMin("0.01") BigDecimal ernSpreadWidthPoints,
        @DecimalMin("0.01") BigDecimal ernMinimumNetCredit,
        @DecimalMin("0.0001") BigDecimal optionTickSize,
        @DecimalMin("0.0001") @DecimalMax("1.0000")
        Double woMaximumDeltaDeviation,
        @DecimalMin("0.0001") @DecimalMax("2.0000")
        Double woMaximumRelativeSpread,
        WoProfitTargetFillMode woProfitTargetFillMode
) {
    public HistoricalBacktestRequest(
            LocalDate startDate,
            LocalDate endDate,
            String underlying,
            HistoricalBacktestStrategy strategy,
            BigDecimal initialCapital,
            BigDecimal commissionPerContractPerLeg,
            int simulatedAvailableFundsPercent,
            Double maxRiskPerTradePercent,
            Double maxAvailableFundsPerTradePercent,
            Integer maximumContracts,
            Double nakedMarginStressPercent,
            Double nakedMarginFloorPercent,
            BigDecimal ernTargetPremium,
            Double ernTargetDelta,
            Double ernMaximumDelta,
            Double ernTargetIvToVixRatio,
            Double ernTargetNotionalLeverage
    ) {
        this(startDate, endDate, underlying, strategy, initialCapital,
                commissionPerContractPerLeg, simulatedAvailableFundsPercent,
                maxRiskPerTradePercent, maxAvailableFundsPerTradePercent,
                maximumContracts,
                nakedMarginStressPercent, nakedMarginFloorPercent,
                ernTargetPremium, ernTargetDelta, ernMaximumDelta,
                ernTargetIvToVixRatio, ernTargetNotionalLeverage,
                BigDecimal.ZERO, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null);
    }
}
