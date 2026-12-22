package com.optionsbacktester.research.backtest;

import com.optionsbacktester.backtest.BacktestEngine;
import com.optionsbacktester.backtest.BacktestExitReason;
import com.optionsbacktester.backtest.BacktestReport;
import com.optionsbacktester.backtest.BacktestSettings;
import com.optionsbacktester.backtest.EquityPoint;
import com.optionsbacktester.config.BacktestProperties;
import com.optionsbacktester.domain.OptionType;
import com.optionsbacktester.risk.RiskEngine;
import com.optionsbacktester.risk.RiskPolicy;
import com.optionsbacktester.strategy.EarlyRetirementNowPutSpreadStrategy;
import com.optionsbacktester.strategy.EarlyRetirementNowPutsOnlyStrategy;
import com.optionsbacktester.strategy.ErnPutMode;
import com.optionsbacktester.strategy.OptionsStrategy;
import com.optionsbacktester.strategy.WealthyOptionReplicationStrategy;
import com.optionsbacktester.strategy.WoProfitTargetFillMode;
import com.optionsbacktester.research.calendar.CboeSessionRepository;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class HistoricalBacktestService {

    private static final Logger LOGGER = LoggerFactory.getLogger(
            HistoricalBacktestService.class);

    private static final double DEFAULT_NAKED_MARGIN_STRESS_PERCENT = 20.0;
    private static final double DEFAULT_NAKED_MARGIN_FLOOR_PERCENT = 10.0;
    private static final BigDecimal DEFAULT_ERN_SPX_TARGET_PREMIUM =
            new BigDecimal("0.15");
    private static final BigDecimal DEFAULT_ERN_XSP_TARGET_PREMIUM =
            new BigDecimal("0.015");
    private static final double DEFAULT_ERN_TARGET_DELTA = 0.0032;
    private static final double DEFAULT_ERN_MAXIMUM_DELTA = 0.01;
    private static final double DEFAULT_ERN_TARGET_IV_TO_VIX = 2.0;
    private static final double DEFAULT_ERN_TARGET_NOTIONAL_LEVERAGE = 3.5;
    private static final BigDecimal DEFAULT_ERN_ZERO_DTE_SPX_TARGET_PREMIUM =
            new BigDecimal("0.10");
    private static final BigDecimal DEFAULT_ERN_ZERO_DTE_XSP_TARGET_PREMIUM =
            new BigDecimal("0.01");
    private static final double DEFAULT_ERN_ZERO_DTE_TARGET_DELTA = 0.0039;
    private static final double DEFAULT_ERN_ZERO_DTE_MAXIMUM_DELTA = 0.015;
    private static final double DEFAULT_ERN_ZERO_DTE_TARGET_IV_TO_VIX = 1.5;
    private static final double DEFAULT_ERN_ZERO_DTE_NOTIONAL_LEVERAGE = 1.75;
    private static final double DEFAULT_ERN_SLEEVE_STOP_LOSS_PREMIUM_MULTIPLE = 15.0;
    private static final int DEFAULT_ERN_SLEEVE_STOP_LIMIT_OFFSET_TICKS = 3;
    private static final ErnPutMode DEFAULT_ERN_PUT_MODE = ErnPutMode.BOTH;
    private static final BigDecimal DEFAULT_ERN_MINIMUM_CREDIT = BigDecimal.ZERO;
    private static final double DEFAULT_ERN_MINIMUM_IV_TO_VIX = 0.0;
    private static final boolean DEFAULT_ERN_SAFETY_ENABLED = false;
    private static final BigDecimal DEFAULT_ERN_SPREAD_WIDTH_POINTS =
            new BigDecimal("25");
    private static final BigDecimal DEFAULT_ERN_MINIMUM_NET_CREDIT =
            new BigDecimal("0.10");
    private static final BigDecimal DEFAULT_OPTION_TICK_SIZE =
            new BigDecimal("0.05");
    private static final double DEFAULT_WO_MAXIMUM_DELTA_DEVIATION =
            WealthyOptionReplicationStrategy.DEFAULT_MAXIMUM_DELTA_DEVIATION;
    private static final double DEFAULT_WO_MAXIMUM_RELATIVE_SPREAD =
            WealthyOptionReplicationStrategy.DEFAULT_MAXIMUM_RELATIVE_SPREAD;
    private static final WoProfitTargetFillMode
            DEFAULT_WO_PROFIT_TARGET_FILL_MODE =
            WoProfitTargetFillMode.ASK_OR_LIQUID_60_PERCENT;
    private static final int MAX_RANGE_DAYS = 3660;

    private final HistoricalBacktestDataRepository data;
    private final BacktestProperties properties;
    private final RiskEngine riskEngine;
    private final CboeSessionRepository sessions;

    public HistoricalBacktestService(
            HistoricalBacktestDataRepository data,
            BacktestProperties properties,
            RiskEngine riskEngine,
            CboeSessionRepository sessions
    ) {
        this.data = data;
        this.properties = properties;
        this.riskEngine = riskEngine;
        this.sessions = sessions;
    }

    public HistoricalBacktestResult run(HistoricalBacktestRequest request) {
        ValidatedRequest validated = validate(request);
        var sessionSchedule = sessions.loadRequired(
                request.startDate(), request.endDate());
        List<OptionsStrategy> strategies = backtestStrategies(validated);
        BacktestEngine engine = new BacktestEngine(
                strategies,
                sessionSchedule::expirationCutoff);
        BacktestEngine.StreamingRun backtest = engine.start(
                new BacktestSettings(
                        request.initialCapital(),
                        request.commissionPerContractPerLeg(),
                        request.slippagePerContractPerLeg() == null
                                ? BigDecimal.ZERO
                                : request.slippagePerContractPerLeg(),
                        request.simulatedAvailableFundsPercent()
                ));
        var progress = new HistoricalBacktestProgressLogger(
                validated.strategy(), request.startDate(), request.endDate(),
                backtest::accept, LOGGER::info);
        HistoricalBacktestDataset dataset = data.load(
                validated.underlying(),
                request.startDate(),
                request.endDate(),
                properties.dataset().minimumCandidateDelta(),
                properties.dataset().maximumCandidateDelta(),
                requiredOptionTypes(validated),
                sessionSchedule,
                progress
        );
        progress.complete();
        validateReplicationDataset(validated, dataset);
        BacktestReport report = backtest.finish();
        BacktestReport reportWithWarnings = withWarnings(
                report,
                warnings(validated, dataset)
        );
        BacktestReport responseReport = withOperationEquityCurve(
                reportWithWarnings);
        WoDiagnostics woDiagnostics = woDiagnostics(strategies);
        return new HistoricalBacktestResult(
                validated.underlying(),
                validated.strategy(),
                request.startDate(),
                request.endDate(),
                dataset.tradingDays(),
                dataset.frameCount(),
                dataset.quoteRows(),
                "THETADATA_5M",
                dataset.invalidUnderlyingQuoteRows(),
                dataset.zeroDteQuoteRows(),
                (int) report.tradeLog().stream()
                        .filter(trade -> trade.exitReason()
                                == BacktestExitReason.ESTIMATED_EXPIRATION)
                        .count(),
                dataset.shortCandidateDays(),
                woParameter(validated,
                        validated.woMaximumDeltaDeviation()),
                woParameter(validated,
                        validated.woMaximumRelativeSpread()),
                woParameter(validated,
                        validated.woProfitTargetFillMode()),
                woParameter(validated, validated.woPositionMode()),
                woCallParameter(validated,
                        WealthyOptionReplicationStrategy
                                .CALL_MAXIMUM_ABSOLUTE_PROFIT_TARGET_SPREAD),
                woParameter(validated,
                        woDiagnostics.deltaRejectedEntryFrames()),
                woParameter(validated,
                        woDiagnostics.spreadRejectedEntryFrames()),
                woParameter(validated,
                        woDiagnostics.spreadRejectedProfitTargetFrames()),
                woParameter(validated,
                        woDiagnostics.askOnlyRejectedInferredProfitTargetFrames()),
                woParameter(validated,
                        woDiagnostics.exitOnlyRejectedProfitTargetFrames()),
                woParameter(validated,
                        woDiagnostics.directAskProfitTargetFills()),
                woParameter(validated,
                        woDiagnostics.inferredProfitTargetFills()),
                woCallParameter(validated,
                        woDiagnostics
                                .absoluteSpreadQualifiedProfitTargetFills()),
                validated.maxRiskPerTradePercent(),
                capitalRequirementModel(validated),
                nakedParameter(validated, validated.nakedMarginStressPercent()),
                nakedParameter(validated, validated.nakedMarginFloorPercent()),
                ernParameter(validated, validated.ernTargetPremium()),
                ernParameter(validated, validated.ernTargetDelta()),
                ernParameter(validated, validated.ernMaximumDelta()),
                ernParameter(validated, validated.ernTargetIvToVixRatio()),
                ernParameter(validated, validated.ernTargetNotionalLeverage()),
                ernParameter(validated, validated.ernZeroDteTargetPremium()),
                ernParameter(validated, validated.ernZeroDteTargetDelta()),
                ernParameter(validated, validated.ernZeroDteMaximumDelta()),
                ernParameter(validated,
                        validated.ernZeroDteTargetIvToVixRatio()),
                ernParameter(validated,
                        validated.ernZeroDteTargetNotionalLeverage()),
                ernParameter(validated, validated.ernPutMode()),
                ernParameter(validated, validated.ernOneDteMinimumCredit()),
                ernParameter(validated, validated.ernZeroDteMinimumCredit()),
                ernParameter(validated,
                        validated.ernOneDteMinimumIvToVixRatio()),
                ernParameter(validated,
                        validated.ernZeroDteMinimumIvToVixRatio()),
                ernParameter(validated,
                        validated.ernOneDteStopLossPremiumMultiple()),
                ernParameter(validated,
                        validated.ernOneDteStopLimitOffsetTicks()),
                ernParameter(validated,
                        validated.ernZeroDteStopLossPremiumMultiple()),
                ernParameter(validated,
                        validated.ernZeroDteStopLimitOffsetTicks()),
                ernParameter(validated,
                        validated.ernOneDteSafetyEnabled()),
                ernParameter(validated,
                        validated.ernZeroDteSafetyEnabled()),
                spreadParameter(validated,
                        validated.ernSpreadWidthPoints()),
                spreadParameter(validated,
                        validated.ernMinimumNetCredit()),
                ernParameter(validated, validated.optionTickSize()),
                responseReport
        );
    }

    private void validateReplicationDataset(
            ValidatedRequest request,
            HistoricalBacktestDataset dataset
    ) {
        if (!isWoStrategy(request.strategy())) {
            return;
        }
        if (dataset.zeroDteQuoteRows() == 0) {
            throw new IllegalArgumentException(
                    request.strategy() + " requires 0DTE tracking quotes. "
                            + "Re-import the range with the current ThetaData configuration"
            );
        }
    }

    private BacktestReport withOperationEquityCurve(
            BacktestReport report
    ) {
        List<EquityPoint> curve = new ArrayList<>();
        BigDecimal realizedEquity = report.initialCapital();
        curve.add(new EquityPoint(report.startedAt(), realizedEquity));
        for (var trade : report.tradeLog()) {
            realizedEquity = realizedEquity.add(trade.netPnl());
            EquityPoint lowestEquity = lowestEquityDuringOperation(
                    report.equityCurve(), trade.openedAt(), trade.closedAt(),
                    realizedEquity.subtract(trade.netPnl()), realizedEquity
            );
            curve.add(new EquityPoint(
                    trade.closedAt(), realizedEquity,
                    lowestEquity.equity(), lowestEquity.timestamp()
            ));
        }
        return copyWithEquityCurve(report, curve);
    }

    private EquityPoint lowestEquityDuringOperation(
            List<EquityPoint> markedEquityCurve,
            Instant openedAt,
            Instant closedAt,
            BigDecimal equityBeforeOperation,
            BigDecimal equityAfterOperation
    ) {
        EquityPoint lowest = null;
        int fromIndex = firstPointAtOrAfter(markedEquityCurve, openedAt);
        int toIndex = firstPointAfter(markedEquityCurve, closedAt);
        for (int index = fromIndex; index < toIndex; index++) {
            EquityPoint point = markedEquityCurve.get(index);
            if (lowest == null
                    || point.equity().compareTo(lowest.equity()) < 0) {
                lowest = point;
            }
        }
        if (lowest != null) {
            return lowest;
        }
        return equityBeforeOperation.compareTo(equityAfterOperation) <= 0
                ? new EquityPoint(openedAt, equityBeforeOperation)
                : new EquityPoint(closedAt, equityAfterOperation);
    }

    private int firstPointAtOrAfter(
            List<EquityPoint> curve,
            Instant timestamp
    ) {
        int low = 0;
        int high = curve.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (curve.get(middle).timestamp().isBefore(timestamp)) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    private int firstPointAfter(
            List<EquityPoint> curve,
            Instant timestamp
    ) {
        int low = 0;
        int high = curve.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (!curve.get(middle).timestamp().isAfter(timestamp)) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    private BacktestReport copyWithEquityCurve(
            BacktestReport report,
            List<EquityPoint> equityCurve
    ) {
        return new BacktestReport(
                report.startedAt(), report.endedAt(),
                report.initialCapital(), report.endingCapital(),
                report.netPnl(), report.totalReturnPercent(),
                report.annualizedReturnPercent(),
                report.maximumDrawdownPercent(), report.trades(),
                report.winners(), report.losers(), report.winRatePercent(),
                report.profitFactor(), report.totalCommissions(),
                report.totalSlippage(),
                report.tradeLog(), equityCurve, report.warnings()
        );
    }

    private ValidatedRequest validate(HistoricalBacktestRequest request) {
        if (request == null || request.startDate() == null
                || request.endDate() == null) {
            throw new IllegalArgumentException(
                    "startDate and endDate are required"
            );
        }
        if (request.endDate().isBefore(request.startDate())) {
            throw new IllegalArgumentException(
                    "endDate cannot be before startDate"
            );
        }
        long range = ChronoUnit.DAYS.between(
                request.startDate(), request.endDate()) + 1;
        if (range > MAX_RANGE_DAYS) {
            throw new IllegalArgumentException(
                    "Historical backtests are limited to 10 years per request"
            );
        }
        HistoricalBacktestStrategy strategy = request.strategy() == null
                ? HistoricalBacktestStrategy.WEALTHY_OPTION_PUTS_REPLICATION
                : request.strategy();
        String underlying = request.underlying() == null
                || request.underlying().isBlank()
                ? properties.dataset().defaultUnderlying()
                : request.underlying();
        underlying = underlying.trim().toUpperCase(Locale.ROOT);
        if (!underlying.matches("[A-Z0-9.]{1,12}")) {
            throw new IllegalArgumentException("underlying is invalid");
        }
        BacktestProperties.Risk baseRisk = properties.risk();
        double maxRisk = request.maxRiskPerTradePercent() == null
                ? baseRisk.maxRiskPerTradePercent()
                : request.maxRiskPerTradePercent();
        double maxFunds = request.maxAvailableFundsPerTradePercent() == null
                ? baseRisk.maxAvailableFundsPerTradePercent()
                : request.maxAvailableFundsPerTradePercent();
        int maxContracts = request.maximumContracts() == null
                ? baseRisk.maximumContracts()
                : request.maximumContracts();
        double nakedMarginStress = request.nakedMarginStressPercent() == null
                ? DEFAULT_NAKED_MARGIN_STRESS_PERCENT
                : request.nakedMarginStressPercent();
        double nakedMarginFloor = request.nakedMarginFloorPercent() == null
                ? DEFAULT_NAKED_MARGIN_FLOOR_PERCENT
                : request.nakedMarginFloorPercent();
        BigDecimal ernTargetPremium = request.ernTargetPremium() == null
                ? defaultErnTargetPremium(underlying)
                : request.ernTargetPremium();
        double ernTargetDelta = request.ernTargetDelta() == null
                ? DEFAULT_ERN_TARGET_DELTA
                : request.ernTargetDelta();
        double ernMaximumDelta = request.ernMaximumDelta() == null
                ? DEFAULT_ERN_MAXIMUM_DELTA
                : request.ernMaximumDelta();
        if (ernTargetDelta > ernMaximumDelta) {
            throw new IllegalArgumentException(
                    "ernTargetDelta cannot exceed ernMaximumDelta"
            );
        }
        double ernTargetIvToVix = request.ernTargetIvToVixRatio() == null
                ? DEFAULT_ERN_TARGET_IV_TO_VIX
                : request.ernTargetIvToVixRatio();
        double ernTargetLeverage = request.ernTargetNotionalLeverage() == null
                ? DEFAULT_ERN_TARGET_NOTIONAL_LEVERAGE
                : request.ernTargetNotionalLeverage();
        BigDecimal ernZeroDteTargetPremium =
                request.ernZeroDteTargetPremium() == null
                        ? defaultErnZeroDteTargetPremium(underlying)
                        : request.ernZeroDteTargetPremium();
        double ernZeroDteTargetDelta =
                request.ernZeroDteTargetDelta() == null
                        ? DEFAULT_ERN_ZERO_DTE_TARGET_DELTA
                        : request.ernZeroDteTargetDelta();
        double ernZeroDteMaximumDelta =
                request.ernZeroDteMaximumDelta() == null
                        ? DEFAULT_ERN_ZERO_DTE_MAXIMUM_DELTA
                        : request.ernZeroDteMaximumDelta();
        if (ernZeroDteTargetDelta > ernZeroDteMaximumDelta) {
            throw new IllegalArgumentException(
                    "ernZeroDteTargetDelta cannot exceed "
                            + "ernZeroDteMaximumDelta");
        }
        double ernZeroDteTargetIvToVix =
                request.ernZeroDteTargetIvToVixRatio() == null
                        ? DEFAULT_ERN_ZERO_DTE_TARGET_IV_TO_VIX
                        : request.ernZeroDteTargetIvToVixRatio();
        double ernZeroDteTargetLeverage =
                request.ernZeroDteTargetNotionalLeverage() == null
                        ? DEFAULT_ERN_ZERO_DTE_NOTIONAL_LEVERAGE
                        : request.ernZeroDteTargetNotionalLeverage();
        ErnPutMode ernPutMode = request.ernPutMode() == null
                ? strategy
                        == HistoricalBacktestStrategy
                        .EARLY_RETIREMENT_NOW_PUT_SPREAD
                        ? ErnPutMode.ONE_DTE_ONLY
                        : DEFAULT_ERN_PUT_MODE
                : request.ernPutMode();
        BigDecimal ernOneDteMinimumCredit =
                request.ernOneDteMinimumCredit() == null
                        ? DEFAULT_ERN_MINIMUM_CREDIT
                        : request.ernOneDteMinimumCredit();
        BigDecimal ernZeroDteMinimumCredit =
                request.ernZeroDteMinimumCredit() == null
                        ? DEFAULT_ERN_MINIMUM_CREDIT
                        : request.ernZeroDteMinimumCredit();
        double ernOneDteMinimumIvToVix =
                request.ernOneDteMinimumIvToVixRatio() == null
                        ? DEFAULT_ERN_MINIMUM_IV_TO_VIX
                        : request.ernOneDteMinimumIvToVixRatio();
        double ernZeroDteMinimumIvToVix =
                request.ernZeroDteMinimumIvToVixRatio() == null
                        ? DEFAULT_ERN_MINIMUM_IV_TO_VIX
                        : request.ernZeroDteMinimumIvToVixRatio();
        if (ernOneDteMinimumIvToVix > ernTargetIvToVix) {
            throw new IllegalArgumentException(
                    "ernOneDteMinimumIvToVixRatio cannot exceed "
                            + "ernTargetIvToVixRatio");
        }
        if (ernZeroDteMinimumIvToVix > ernZeroDteTargetIvToVix) {
            throw new IllegalArgumentException(
                    "ernZeroDteMinimumIvToVixRatio cannot exceed "
                            + "ernZeroDteTargetIvToVixRatio");
        }
        double ernOneDteStopLossPremiumMultiple =
                request.ernOneDteStopLossPremiumMultiple() == null
                        ? DEFAULT_ERN_SLEEVE_STOP_LOSS_PREMIUM_MULTIPLE
                        : request.ernOneDteStopLossPremiumMultiple();
        int ernOneDteStopLimitOffsetTicks =
                request.ernOneDteStopLimitOffsetTicks() == null
                        ? DEFAULT_ERN_SLEEVE_STOP_LIMIT_OFFSET_TICKS
                        : request.ernOneDteStopLimitOffsetTicks();
        double ernZeroDteStopLossPremiumMultiple =
                request.ernZeroDteStopLossPremiumMultiple() == null
                        ? DEFAULT_ERN_SLEEVE_STOP_LOSS_PREMIUM_MULTIPLE
                        : request.ernZeroDteStopLossPremiumMultiple();
        int ernZeroDteStopLimitOffsetTicks =
                request.ernZeroDteStopLimitOffsetTicks() == null
                        ? DEFAULT_ERN_SLEEVE_STOP_LIMIT_OFFSET_TICKS
                        : request.ernZeroDteStopLimitOffsetTicks();
        boolean ernOneDteSafetyEnabled =
                request.ernOneDteSafetyEnabled() == null
                        ? DEFAULT_ERN_SAFETY_ENABLED
                        : request.ernOneDteSafetyEnabled();
        boolean ernZeroDteSafetyEnabled =
                request.ernZeroDteSafetyEnabled() == null
                        ? DEFAULT_ERN_SAFETY_ENABLED
                        : request.ernZeroDteSafetyEnabled();
        BigDecimal ernSpreadWidthPoints =
                request.ernSpreadWidthPoints() == null
                        ? DEFAULT_ERN_SPREAD_WIDTH_POINTS
                        : request.ernSpreadWidthPoints();
        BigDecimal ernMinimumNetCredit =
                request.ernMinimumNetCredit() == null
                        ? DEFAULT_ERN_MINIMUM_NET_CREDIT
                        : request.ernMinimumNetCredit();
        BigDecimal optionTickSize = request.optionTickSize() == null
                ? DEFAULT_OPTION_TICK_SIZE
                : request.optionTickSize();
        double woMaximumDeltaDeviation =
                request.woMaximumDeltaDeviation() == null
                        ? DEFAULT_WO_MAXIMUM_DELTA_DEVIATION
                        : request.woMaximumDeltaDeviation();
        double woMaximumRelativeSpread =
                request.woMaximumRelativeSpread() == null
                        ? DEFAULT_WO_MAXIMUM_RELATIVE_SPREAD
                        : request.woMaximumRelativeSpread();
        WoProfitTargetFillMode woProfitTargetFillMode =
                request.woProfitTargetFillMode() == null
                        ? DEFAULT_WO_PROFIT_TARGET_FILL_MODE
                        : request.woProfitTargetFillMode();
        WoPositionMode woPositionMode = woPositionMode(strategy);
        if (optionTickSize.signum() <= 0) {
            throw new IllegalArgumentException(
                    "optionTickSize must be positive");
        }
        if (strategy == HistoricalBacktestStrategy
                .EARLY_RETIREMENT_NOW_PUT_SPREAD) {
            if (ernPutMode != ErnPutMode.ONE_DTE_ONLY) {
                throw new IllegalArgumentException(
                        "EARLY_RETIREMENT_NOW_PUT_SPREAD supports only ernPutMode ONE_DTE_ONLY");
            }
            if (ernMinimumNetCredit.compareTo(
                    ernSpreadWidthPoints) >= 0) {
                throw new IllegalArgumentException(
                        "ernMinimumNetCredit must be below ernSpreadWidthPoints");
            }
        }
        return new ValidatedRequest(
                underlying,
                strategy,
                maxRisk,
                maxFunds,
                maxContracts,
                nakedMarginStress,
                nakedMarginFloor,
                ernTargetPremium,
                ernTargetDelta,
                ernMaximumDelta,
                ernTargetIvToVix,
                ernTargetLeverage,
                ernZeroDteTargetPremium,
                ernZeroDteTargetDelta,
                ernZeroDteMaximumDelta,
                ernZeroDteTargetIvToVix,
                ernZeroDteTargetLeverage,
                ernPutMode,
                ernOneDteMinimumCredit,
                ernZeroDteMinimumCredit,
                ernOneDteMinimumIvToVix,
                ernZeroDteMinimumIvToVix,
                ernOneDteStopLossPremiumMultiple,
                ernOneDteStopLimitOffsetTicks,
                ernZeroDteStopLossPremiumMultiple,
                ernZeroDteStopLimitOffsetTicks,
                ernOneDteSafetyEnabled,
                ernZeroDteSafetyEnabled,
                ernSpreadWidthPoints,
                ernMinimumNetCredit,
                optionTickSize,
                woMaximumDeltaDeviation,
                woMaximumRelativeSpread,
                woProfitTargetFillMode,
                woPositionMode
        );
    }

    private BigDecimal defaultErnTargetPremium(String underlying) {
        return underlying.equals("XSP")
                ? DEFAULT_ERN_XSP_TARGET_PREMIUM
                : DEFAULT_ERN_SPX_TARGET_PREMIUM;
    }

    private BigDecimal defaultErnZeroDteTargetPremium(String underlying) {
        return underlying.equals("XSP")
                ? DEFAULT_ERN_ZERO_DTE_XSP_TARGET_PREMIUM
                : DEFAULT_ERN_ZERO_DTE_SPX_TARGET_PREMIUM;
    }

    private List<OptionsStrategy> backtestStrategies(ValidatedRequest request) {
        if (isWoStrategy(request.strategy())) {
            List<OptionsStrategy> sleeves = new ArrayList<>();
            if (request.woPositionMode().includesPuts()) {
                sleeves.add(wealthyOptionPutSleeve(
                        request, "PUT_055", 0.055, 74, 25));
                sleeves.add(wealthyOptionPutSleeve(
                        request, "PUT_065", 0.065, 72, 30));
                sleeves.add(wealthyOptionPutSleeve(
                        request, "PUT_075", 0.075, 69, 25));
            }
            if (request.woPositionMode().includesCalls()) {
                sleeves.add(wealthyOptionCallSleeve(
                        request, "CALL_020", 0.020, 78, 25));
                sleeves.add(wealthyOptionCallSleeve(
                        request, "CALL_025", 0.025, 80, 30));
                sleeves.add(wealthyOptionCallSleeve(
                        request, "CALL_030", 0.030, 83, 25));
            }
            return List.copyOf(sleeves);
        }
        if (request.strategy()
                == HistoricalBacktestStrategy.EARLY_RETIREMENT_NOW_PUTS_ONLY) {
            var overnight = new EarlyRetirementNowPutsOnlyStrategy.PutSleeveSettings(
                    request.ernTargetPremium(), request.ernTargetDelta(),
                    request.ernMaximumDelta(),
                    request.ernTargetIvToVixRatio(),
                    request.ernTargetNotionalLeverage());
            var zeroDte = new EarlyRetirementNowPutsOnlyStrategy.PutSleeveSettings(
                    request.ernZeroDteTargetPremium(),
                    request.ernZeroDteTargetDelta(),
                    request.ernZeroDteMaximumDelta(),
                    request.ernZeroDteTargetIvToVixRatio(),
                    request.ernZeroDteTargetNotionalLeverage());
            var overnightExecution =
                    new EarlyRetirementNowPutsOnlyStrategy.PutSleeveExecutionSettings(
                            request.ernOneDteMinimumCredit(),
                            request.ernOneDteMinimumIvToVixRatio(),
                            request.ernOneDteStopLossPremiumMultiple(),
                            request.ernOneDteStopLimitOffsetTicks(),
                            request.ernOneDteSafetyEnabled());
            var zeroDteExecution =
                    new EarlyRetirementNowPutsOnlyStrategy.PutSleeveExecutionSettings(
                            request.ernZeroDteMinimumCredit(),
                            request.ernZeroDteMinimumIvToVixRatio(),
                            request.ernZeroDteStopLossPremiumMultiple(),
                            request.ernZeroDteStopLimitOffsetTicks(),
                            request.ernZeroDteSafetyEnabled());
            return List.of(new EarlyRetirementNowPutsOnlyStrategy(
                    request.underlying(), request.ernPutMode(),
                    overnight, zeroDte, overnightExecution, zeroDteExecution,
                    request.optionTickSize(),
                    request.nakedMarginStressPercent(),
                    request.nakedMarginFloorPercent(),
                    riskPolicy(request),
                    riskEngine
            ));
        }
        if (request.strategy()
                == HistoricalBacktestStrategy
                .EARLY_RETIREMENT_NOW_PUT_SPREAD) {
            return List.of(new EarlyRetirementNowPutSpreadStrategy(
                    request.underlying(),
                    request.ernTargetPremium(),
                    request.ernTargetDelta(),
                    request.ernMaximumDelta(),
                    request.ernTargetIvToVixRatio(),
                    request.ernOneDteMinimumCredit(),
                    request.ernOneDteMinimumIvToVixRatio(),
                    request.ernOneDteSafetyEnabled(),
                    request.ernSpreadWidthPoints(),
                    request.ernMinimumNetCredit(),
                    request.ernOneDteStopLossPremiumMultiple(),
                    request.ernOneDteStopLimitOffsetTicks(),
                    request.optionTickSize(),
                    riskPolicy(request),
                    riskEngine
            ));
        }
        throw new IllegalArgumentException(
                "Unsupported historical backtest strategy: " + request.strategy()
        );
    }

    private OptionsStrategy wealthyOptionPutSleeve(
            ValidatedRequest request,
            String suffix,
            double delta,
            double profitTargetPercent,
            double allocationPercent
    ) {
        return new WealthyOptionReplicationStrategy(
                request.strategy().name() + "_" + suffix,
                request.underlying(),
                OptionType.PUT,
                delta,
                request.woMaximumDeltaDeviation(),
                request.woMaximumRelativeSpread(),
                request.woProfitTargetFillMode(),
                profitTargetPercent,
                allocationPercent,
                20.0,
                1,
                4,
                null
        );
    }

    private OptionsStrategy wealthyOptionCallSleeve(
            ValidatedRequest request,
            String suffix,
            double delta,
            double profitTargetPercent,
            double allocationPercent
    ) {
        return new WealthyOptionReplicationStrategy(
                request.strategy().name() + "_" + suffix,
                request.underlying(),
                OptionType.CALL,
                delta,
                request.woMaximumDeltaDeviation(),
                request.woMaximumRelativeSpread(),
                request.woProfitTargetFillMode(),
                profitTargetPercent,
                allocationPercent,
                20.0,
                1,
                4,
                null,
                LocalTime.of(15, 0),
                65.0,
                false
        );
    }

    private Set<OptionType> requiredOptionTypes(ValidatedRequest request) {
        if (!isWoStrategy(request.strategy())) {
            return Set.of(OptionType.PUT);
        }
        return switch (request.woPositionMode()) {
            case PUTS_ONLY -> Set.of(OptionType.PUT);
            case CALLS_ONLY -> Set.of(OptionType.CALL);
            case PUTS_AND_CALLS -> Set.of(OptionType.PUT, OptionType.CALL);
        };
    }

    private WoPositionMode woPositionMode(
            HistoricalBacktestStrategy strategy
    ) {
        return switch (strategy) {
            case WEALTHY_OPTION_PUTS_REPLICATION -> WoPositionMode.PUTS_ONLY;
            case WEALTHY_OPTION_CALLS_REPLICATION -> WoPositionMode.CALLS_ONLY;
            case WEALTHY_OPTION_PUTS_AND_CALLS_REPLICATION ->
                    WoPositionMode.PUTS_AND_CALLS;
            default -> WoPositionMode.PUTS_ONLY;
        };
    }

    private boolean isWoStrategy(HistoricalBacktestStrategy strategy) {
        return strategy == HistoricalBacktestStrategy
                .WEALTHY_OPTION_PUTS_REPLICATION
                || strategy == HistoricalBacktestStrategy
                .WEALTHY_OPTION_CALLS_REPLICATION
                || strategy == HistoricalBacktestStrategy
                .WEALTHY_OPTION_PUTS_AND_CALLS_REPLICATION;
    }

    private RiskPolicy riskPolicy(ValidatedRequest request) {
        BacktestProperties.Risk base = properties.risk();
        return new RiskPolicy(
                request.maxRiskPerTradePercent(),
                base.maxDailyLossPercent(),
                base.maxMonthlyLossPercent(),
                base.minimumAvailableFundsPercent(),
                request.maxAvailableFundsPerTradePercent(),
                request.maximumContracts()
        );
    }

    private List<String> warnings(
            ValidatedRequest request,
            HistoricalBacktestDataset dataset
    ) {
        List<String> warnings = new ArrayList<>();
        warnings.add(
                "ThetaData NBBO and first-order Greeks are evaluated at five-minute frames"
        );
        warnings.add(
                "Five-minute sampling cannot reproduce fills or triggers occurring between frames"
        );
        warnings.add(
                "Historical VIX uses the last Cboe close strictly before each trading date"
        );
        warnings.add(
                "Market frames follow the persisted Cboe session calendar: 09:30-16:00 on regular days, 09:30-13:00 on half days, with holidays and post-close rows excluded"
        );
        warnings.add(
                "Historical backtests require that prior VIX close to be no more than seven calendar days old; no fixed VIX fallback is used"
        );
        if (dataset.invalidUnderlyingQuoteRows() > 0) {
            warnings.add(
                    dataset.invalidUnderlyingQuoteRows()
                            + " ThetaData option rows had a missing or non-positive underlying price; a complete 09:30 frame is retained as exit-only only when the immediately prior Cboe session supplies a valid last underlying price, and other invalid rows are excluded"
            );
        }
        warnings.add(
                "Annualized return from a short sample can be highly misleading"
        );
        if (request.strategy()
                == HistoricalBacktestStrategy.EARLY_RETIREMENT_NOW_PUTS_ONLY) {
            warnings.add(
                    "ERN puts-only mode " + request.ernPutMode()
                            + " is modeled with independently configurable sleeves: one same-day put and one overnight next-expiration put when enabled"
            );
            warnings.add(
                    "ERN safety filters and balanced candidate ranking: 1DTE="
                            + request.ernOneDteSafetyEnabled()
                            + ", 0DTE="
                            + request.ernZeroDteSafetyEnabled()
            );
            warnings.add(
                    "The author's calls, tactical long-DTE puts and discretionary intraday entries are excluded"
            );
            warnings.add(
                    "The author does not publish exact stop-limit parameters; this model activates a persistent buy limit at the premium-multiple stop plus a configurable tick offset, observed at five-minute frames"
            );
            warnings.add(
                    "The same-day put is skipped when the open overnight put is ITM, above 10 delta, above five times its entry premium or lacks a current quote"
            );
            if (request.underlying().equals("XSP")) {
                warnings.add(
                        "XSP is used as a one-tenth-size implementation proxy for the author's SPX trades; fixed per-contract commissions can materially change the economics"
                );
            } else if (!request.underlying().equals("SPXW")) {
                warnings.add(
                        request.underlying()
                                + " does not exactly select ThetaData's PM-settled SPX weekly series (SPXW)"
                );
            }
            warnings.add(
                    "Notional leverage is capped by a Reg-T-like estimate, not a broker margin quote"
            );
            warnings.add(
                    "The overnight and same-day sleeves are sized with separate per-trade budgets; aggregate broker margin expansion is not reproduced"
            );
        } else if (request.strategy()
                == HistoricalBacktestStrategy
                .EARLY_RETIREMENT_NOW_PUT_SPREAD) {
            warnings.add(
                    "DEFINED-RISK ADAPTATION: the ERN overnight short put is paired with a lower put on the requested underlying; this protective leg is not part of the author's naked-put strategy"
            );
            warnings.add(
                    "Only the overnight next-expiration 1DTE sleeve is modeled; calls, same-day puts and tactical trades are excluded"
            );
            warnings.add(
                    "Spread entry uses short bid minus long ask and exit uses short ask minus long bid; historical combo-order NBBO and fill priority are unavailable"
            );
            warnings.add(
                    "The stop is triggered by the short put ask and closes both legs when the persistent short-leg stop-limit becomes executable at a five-minute frame"
            );
            warnings.add(
                    "Sizing uses the configured spread width minus net credit as maximum loss; broker house margin and liquidation rules are not reproduced"
            );
        } else if (isWoStrategy(request.strategy())) {
            warnings.add(
                    "REPLICATION scope: " + request.woPositionMode()
                            + "; puts and calls are independent sleeves, not synchronized strangles"
            );
            if (request.woPositionMode().includesPuts()) {
                warnings.add(
                        "WO puts: three independent naked-put sleeves use 5.5/6.5/7.5 delta, 74/72/69% GTC profit targets and 25/30/25% allocations"
                );
            }
            if (request.woPositionMode().includesCalls()) {
                warnings.add(
                        "WO calls: three independent naked-call sleeves use 2/2.5/3 delta, 78/80/83% GTC profit targets, 25/30/25% allocations and no entries at or after 15:00 New York time"
                );
                warnings.add(
                        "Call entries and inferred exits use the published 65%-of-spread assumption; calls do not use the puts' final-ten-minute expiration overlap"
                );
                warnings.add(
                        "Call profit-target inference accepts either the configured relative-spread guard or an absolute spread no wider than $"
                                + WealthyOptionReplicationStrategy
                                .CALL_MAXIMUM_ABSOLUTE_PROFIT_TARGET_SPREAD
                                + "; the absolute alternative accommodates normal low-premium one- or two-tick quotes"
                );
            }
            warnings.add(
                    "Expiration is selected before strike: the nearest available 1-4 DTE expiration is used, and new 0DTE entries are forbidden"
            );
            warnings.add(
                    "Entry data-quality guards reject a selected quote when its absolute target-delta deviation exceeds "
                            + request.woMaximumDeltaDeviation()
                            + " or its (ask-bid)/mid relative spread exceeds "
                            + request.woMaximumRelativeSpread()
                            + "; the sleeve retries on the next available frame"
            );
            if (request.woProfitTargetFillMode()
                    == WoProfitTargetFillMode.ASK_ONLY) {
                warnings.add(
                        "GTC ASK_ONLY fills require the observed five-minute ask to be at or below the limit; no inside-spread profit-target execution is inferred"
                );
            } else {
                warnings.add(
                        "GTC fills are discrete observations: an observed ask at or below the limit is directly marketable; otherwise the sleeve's published spread percentage (60% puts, 65% calls) may infer a fill only when the quote passes the relative-spread guard"
                );
            }
            warnings.add(
                    "Recovered 09:30 exit-only frames with an invalid underlying may mark open positions at the observed ask but cannot prove a profit-target fill; execution waits for a normal frame"
            );
            if (request.woPositionMode().includesPuts()) {
                warnings.add(
                        "Put entries after 09:34 use a 60% bid/ask-spread fill; an expiring put may overlap its replacement during the final ten minutes"
                );
            }
            warnings.add(
                    "A one-minute re-entry delay is rounded to the next available five-minute frame; spread impact is embedded in entryCreditPerSpread rather than totalSlippage"
            );
            warnings.add(
                    "Buy-to-close commission is waived when the closing debit is $0.05 or less"
            );
            warnings.add(
                    "Losing positions are held to expiration; VIX, event-risk, stop-loss, roll, minimum-credit and daily/monthly loss filters are ignored"
            );
            warnings.add(
                    "Sizing uses short strike * 20% * multiplier; broker margin expansion and forced liquidation are not simulated"
            );
            warnings.add(request.woPositionMode()
                    == WoPositionMode.PUTS_AND_CALLS
                    ? "This mode reproduces the published six option sleeves; return on idle cash/VGSH remains excluded"
                    : "This mode runs only the requested WO option side; return on idle cash/VGSH remains excluded");
            if (!request.underlying().equals("SPXW")) {
                warnings.add(
                        request.underlying()
                                + " does not exactly select ThetaData's PM-settled SPX weekly series (SPXW)"
                );
            }
        }
        return warnings;
    }

    private String capitalRequirementModel(ValidatedRequest request) {
        if (isWoStrategy(request.strategy())) {
            return request.woPositionMode() == WoPositionMode.PUTS_ONLY
                    ? "WEALTHY_OPTION_ASSUMED_20_PERCENT_BELOW_SHORT_STRIKE"
                    : "WEALTHY_OPTION_ASSUMED_20_PERCENT_ADVERSE_MOVE_FROM_SHORT_STRIKE";
        }
        if (request.strategy()
                == HistoricalBacktestStrategy.EARLY_RETIREMENT_NOW_PUTS_ONLY) {
            return "NOTIONAL_LEVERAGE_CAPPED_BY_REG_T_LIKE_MARGIN";
        }
        if (request.strategy()
                == HistoricalBacktestStrategy
                .EARLY_RETIREMENT_NOW_PUT_SPREAD) {
            return "DEFINED_RISK_SPREAD_MAXIMUM_LOSS";
        }
        throw new IllegalArgumentException(
                "Unsupported historical backtest strategy: " + request.strategy()
        );
    }

    private Double nakedParameter(ValidatedRequest request, double value) {
        return usesEstimatedNakedMargin(request)
                ? value
                : null;
    }

    private boolean usesEstimatedNakedMargin(ValidatedRequest request) {
        return request.strategy()
                == HistoricalBacktestStrategy.EARLY_RETIREMENT_NOW_PUTS_ONLY;
    }

    private BigDecimal spreadParameter(
            ValidatedRequest request,
            BigDecimal value
    ) {
        return request.strategy()
                == HistoricalBacktestStrategy
                .EARLY_RETIREMENT_NOW_PUT_SPREAD
                ? value
                : null;
    }

    private BigDecimal ernParameter(
            ValidatedRequest request,
            BigDecimal value
    ) {
        return usesErnParameters(request) ? value : null;
    }

    private Double ernParameter(ValidatedRequest request, double value) {
        return usesErnParameters(request) ? value : null;
    }

    private Integer ernParameter(ValidatedRequest request, int value) {
        return usesErnParameters(request) ? value : null;
    }

    private ErnPutMode ernParameter(
            ValidatedRequest request,
            ErnPutMode value
    ) {
        return usesErnParameters(request) ? value : null;
    }

    private Boolean ernParameter(
            ValidatedRequest request,
            boolean value
    ) {
        return usesErnParameters(request) ? value : null;
    }

    private Double woParameter(ValidatedRequest request, double value) {
        return usesWoParameters(request) ? value : null;
    }

    private Long woParameter(ValidatedRequest request, long value) {
        return usesWoParameters(request) ? value : null;
    }

    private WoProfitTargetFillMode woParameter(
            ValidatedRequest request,
            WoProfitTargetFillMode value
    ) {
        return usesWoParameters(request) ? value : null;
    }

    private WoPositionMode woParameter(
            ValidatedRequest request,
            WoPositionMode value
    ) {
        return usesWoParameters(request) ? value : null;
    }

    private BigDecimal woCallParameter(
            ValidatedRequest request,
            BigDecimal value
    ) {
        return request.woPositionMode().includesCalls() ? value : null;
    }

    private Long woCallParameter(ValidatedRequest request, long value) {
        return request.woPositionMode().includesCalls() ? value : null;
    }

    private boolean usesWoParameters(ValidatedRequest request) {
        return isWoStrategy(request.strategy());
    }

    private WoDiagnostics woDiagnostics(List<OptionsStrategy> strategies) {
        List<WealthyOptionReplicationStrategy> sleeves = strategies.stream()
                .filter(WealthyOptionReplicationStrategy.class::isInstance)
                .map(WealthyOptionReplicationStrategy.class::cast)
                .toList();
        return new WoDiagnostics(
                sleeves.stream().mapToLong(
                        WealthyOptionReplicationStrategy::deltaRejectedEntryFrames)
                        .sum(),
                sleeves.stream().mapToLong(
                        WealthyOptionReplicationStrategy::spreadRejectedEntryFrames)
                        .sum(),
                sleeves.stream().mapToLong(
                        WealthyOptionReplicationStrategy::spreadRejectedProfitTargetFrames)
                        .sum(),
                sleeves.stream().mapToLong(
                        WealthyOptionReplicationStrategy::askOnlyRejectedInferredProfitTargetFrames)
                        .sum(),
                sleeves.stream().mapToLong(
                        WealthyOptionReplicationStrategy::exitOnlyRejectedProfitTargetFrames)
                        .sum(),
                sleeves.stream().mapToLong(
                        WealthyOptionReplicationStrategy::directAskProfitTargetFills)
                        .sum(),
                sleeves.stream().mapToLong(
                        WealthyOptionReplicationStrategy::inferredProfitTargetFills)
                        .sum(),
                sleeves.stream().mapToLong(
                        WealthyOptionReplicationStrategy::absoluteSpreadQualifiedProfitTargetFills)
                        .sum());
    }

    private boolean usesErnParameters(ValidatedRequest request) {
        return request.strategy()
                == HistoricalBacktestStrategy.EARLY_RETIREMENT_NOW_PUTS_ONLY
                || request.strategy()
                == HistoricalBacktestStrategy
                .EARLY_RETIREMENT_NOW_PUT_SPREAD;
    }

    private BacktestReport withWarnings(
            BacktestReport report,
            List<String> additionalWarnings
    ) {
        List<String> warnings = new ArrayList<>(report.warnings());
        warnings.addAll(additionalWarnings);
        return new BacktestReport(
                report.startedAt(),
                report.endedAt(),
                report.initialCapital(),
                report.endingCapital(),
                report.netPnl(),
                report.totalReturnPercent(),
                report.annualizedReturnPercent(),
                report.maximumDrawdownPercent(),
                report.trades(),
                report.winners(),
                report.losers(),
                report.winRatePercent(),
                report.profitFactor(),
                report.totalCommissions(),
                report.totalSlippage(),
                report.tradeLog(),
                report.equityCurve(),
                warnings
        );
    }

    private record ValidatedRequest(
            String underlying,
            HistoricalBacktestStrategy strategy,
            double maxRiskPerTradePercent,
            double maxAvailableFundsPerTradePercent,
            int maximumContracts,
            double nakedMarginStressPercent,
            double nakedMarginFloorPercent,
            BigDecimal ernTargetPremium,
            double ernTargetDelta,
            double ernMaximumDelta,
            double ernTargetIvToVixRatio,
            double ernTargetNotionalLeverage,
            BigDecimal ernZeroDteTargetPremium,
            double ernZeroDteTargetDelta,
            double ernZeroDteMaximumDelta,
            double ernZeroDteTargetIvToVixRatio,
            double ernZeroDteTargetNotionalLeverage,
            ErnPutMode ernPutMode,
            BigDecimal ernOneDteMinimumCredit,
            BigDecimal ernZeroDteMinimumCredit,
            double ernOneDteMinimumIvToVixRatio,
            double ernZeroDteMinimumIvToVixRatio,
            double ernOneDteStopLossPremiumMultiple,
            int ernOneDteStopLimitOffsetTicks,
            double ernZeroDteStopLossPremiumMultiple,
            int ernZeroDteStopLimitOffsetTicks,
            boolean ernOneDteSafetyEnabled,
            boolean ernZeroDteSafetyEnabled,
            BigDecimal ernSpreadWidthPoints,
            BigDecimal ernMinimumNetCredit,
            BigDecimal optionTickSize,
            double woMaximumDeltaDeviation,
            double woMaximumRelativeSpread,
            WoProfitTargetFillMode woProfitTargetFillMode,
            WoPositionMode woPositionMode
    ) {
    }

    private record WoDiagnostics(
            long deltaRejectedEntryFrames,
            long spreadRejectedEntryFrames,
            long spreadRejectedProfitTargetFrames,
            long askOnlyRejectedInferredProfitTargetFrames,
            long exitOnlyRejectedProfitTargetFrames,
            long directAskProfitTargetFills,
            long inferredProfitTargetFills,
            long absoluteSpreadQualifiedProfitTargetFills
    ) {
    }
}
