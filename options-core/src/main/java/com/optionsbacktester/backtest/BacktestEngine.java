package com.optionsbacktester.backtest;

import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.CboeSessionCalendar;
import com.optionsbacktester.domain.ExpirationCutoff;
import com.optionsbacktester.domain.ExpirationSchedule;
import com.optionsbacktester.domain.PortfolioSnapshot;
import com.optionsbacktester.domain.PositionAction;
import com.optionsbacktester.domain.PositionDecisionReason;
import com.optionsbacktester.domain.PositionEvaluation;
import com.optionsbacktester.domain.StrategyEvaluation;
import com.optionsbacktester.strategy.BacktestExecutionRules;
import com.optionsbacktester.strategy.OptionsStrategy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class BacktestEngine {

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private final List<OptionsStrategy> strategies;
    private final ExpirationSchedule expirationSchedule;

    public BacktestEngine(OptionsStrategy strategy) {
        this(List.of(strategy));
    }

    public BacktestEngine(List<OptionsStrategy> strategies) {
        this(strategies, expiration -> {
            LocalDate sessionDate = CboeSessionCalendar.session(expiration)
                    .isPresent()
                    ? expiration
                    : CboeSessionCalendar.previousSessionDate(expiration);
            return new ExpirationCutoff(
                    sessionDate,
                    CboeSessionCalendar.closeTime(sessionDate));
        });
    }

    public BacktestEngine(
            List<OptionsStrategy> strategies,
            ExpirationSchedule expirationSchedule
    ) {
        if (strategies == null || strategies.isEmpty()
                || strategies.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException(
                    "At least one strategy is required");
        }
        this.strategies = List.copyOf(strategies);
        this.expirationSchedule = java.util.Objects.requireNonNull(
                expirationSchedule, "expirationSchedule is required");
    }

    public BacktestReport run(List<MarketSnapshot> inputFrames, BacktestSettings settings) {
        if (inputFrames == null || inputFrames.size() < 2) {
            throw new IllegalArgumentException("At least two market frames are required");
        }

        List<MarketSnapshot> frames = inputFrames.stream()
                .sorted(Comparator.comparing(MarketSnapshot::timestamp))
                .toList();
        StreamingRun run = start(settings);
        frames.forEach(run::accept);
        return run.finish();
    }

    /**
     * Starts an incremental backtest. The caller may feed chronologically
     * ordered frames directly from a database cursor, so complete historical
     * option chains do not need to be retained in heap.
     */
    public StreamingRun start(BacktestSettings settings) {
        return new StreamingRun(settings);
    }

    public final class StreamingRun {
        private final BacktestSettings settings;
        private final List<StrategySlot> slots = strategies.stream()
                .map(StrategySlot::new)
                .toList();
        private final List<BacktestTrade> trades = new ArrayList<>();
        private final List<EquityPoint> equityCurve = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();
        private BigDecimal realizedPnl = BigDecimal.ZERO;
        private BigDecimal dayStartEquity;
        private BigDecimal monthStartEquity;
        private LocalDate currentDay;
        private YearMonth currentMonth;
        private MarketSnapshot previousFrame;
        private MarketSnapshot pendingFrame;
        private MarketSnapshot lastProcessedFrame;
        private int acceptedFrames;
        private boolean stopped;
        private boolean finished;

        private StreamingRun(BacktestSettings settings) {
            this.settings = java.util.Objects.requireNonNull(
                    settings, "settings is required");
            this.dayStartEquity = settings.initialCapital();
            this.monthStartEquity = settings.initialCapital();
        }

        public void accept(MarketSnapshot frame) {
            if (finished) {
                throw new IllegalStateException("Backtest is already finished");
            }
            java.util.Objects.requireNonNull(frame, "frame is required");
            if (stopped) {
                return;
            }
            if (pendingFrame != null
                    && !frame.timestamp().isAfter(pendingFrame.timestamp())) {
                throw new IllegalArgumentException(
                        "Market frame timestamps must be unique and ordered");
            }
            acceptedFrames++;
            if (pendingFrame != null) {
                process(pendingFrame, false);
                if (stopped) {
                    pendingFrame = null;
                    return;
                }
            }
            pendingFrame = frame;
        }

        public BacktestReport finish() {
            if (finished) {
                throw new IllegalStateException("Backtest is already finished");
            }
            finished = true;
            if (acceptedFrames < 2) {
                throw new IllegalArgumentException(
                        "At least two market frames are required");
            }
            if (!stopped && pendingFrame != null) {
                process(pendingFrame, true);
                pendingFrame = null;
            }
            MarketSnapshot lastFrame = lastProcessedFrame;
            closeEndOfDataPositions(lastFrame);
            replaceLastEquityPoint(
                    equityCurve,
                    lastFrame.timestamp(),
                    settings.initialCapital().add(realizedPnl)
                            .add(unrealizedPnl(slots, lastFrame))
            );
            return buildReport(
                    settings.initialCapital(), realizedPnl, trades,
                    equityCurve, warnings);
        }

        private void process(MarketSnapshot frame, boolean isLastFrame) {
            LocalDate frameDay = tradingDay(frame);
            YearMonth frameMonth = YearMonth.from(frameDay);

            if (currentDay == null) {
                currentDay = frameDay;
                currentMonth = frameMonth;
            }

            BigDecimal unrealizedBeforeActions = unrealizedPnl(slots, frame);
            BigDecimal markedEquity = settings.initialCapital()
                    .add(realizedPnl)
                    .add(unrealizedBeforeActions);

            if (!frameDay.equals(currentDay)) {
                currentDay = frameDay;
                dayStartEquity = markedEquity;
            }
            if (!frameMonth.equals(currentMonth)) {
                currentMonth = frameMonth;
                monthStartEquity = markedEquity;
            }

            for (StrategySlot slot : slots) {
                List<OpenSpread> positionsToClose = new ArrayList<>();
                for (OpenSpread position : slot.positions) {
                    Optional<BacktestTrade> closed = closeIfRequired(
                            slot.strategy,
                            position,
                            frame,
                            previousFrame,
                            settings.commissionPerContractPerLeg(),
                            settings.slippagePerContractPerLeg()
                    );
                    if (closed.isPresent()) {
                        trades.add(closed.get());
                        if (closed.get().exitReason()
                                == BacktestExitReason.ESTIMATED_EXPIRATION) {
                            addWarningOnce(warnings,
                                    "One or more expiration settlements were estimated because the expiration session was incomplete or missing");
                        }
                        realizedPnl = realizedPnl.add(closed.get().netPnl());
                        positionsToClose.add(position);
                        slot.nextEntryAt = laterOf(
                                slot.nextEntryAt,
                                closed.get().closedAt().plus(
                                        executionRules(slot.strategy)
                                                .minimumReentryDelay())
                        );
                    }
                }
                slot.positions.removeAll(positionsToClose);
            }
            markedEquity = settings.initialCapital()
                    .add(realizedPnl)
                    .add(unrealizedPnl(slots, frame));

            if (allClosed(slots) && markedEquity.signum() <= 0) {
                equityCurve.add(new EquityPoint(
                        frame.timestamp(), money(markedEquity)));
                addWarningOnce(warnings,
                        "Backtest stopped because net liquidation reached zero or became negative");
                previousFrame = frame;
                lastProcessedFrame = frame;
                stopped = true;
                return;
            }

            if (markedEquity.signum() > 0 && !isLastFrame
                    && frame.entriesAllowed()) {
                for (StrategySlot slot : slots) {
                    if (canOpenPosition(slot, frame)) {
                        PortfolioSnapshot portfolio = simulatedPortfolio(
                                frame.timestamp(),
                                markedEquity,
                                dayStartEquity,
                                monthStartEquity,
                                settings.simulatedAvailableFundsPercent()
                        );
                        StrategyEvaluation evaluation = slot.strategy.evaluate(
                                frame, portfolio);
                        if (evaluation.proposal().isPresent()) {
                            slot.positions.add(OpenSpread.from(
                                    evaluation.proposal().orElseThrow(),
                                    settings.commissionPerContractPerLeg(),
                                    settings.slippagePerContractPerLeg()
                            ));
                            markedEquity = settings.initialCapital()
                                    .add(realizedPnl)
                                    .add(unrealizedPnl(slots, frame));
                        }
                    }
                }
            }

            equityCurve.add(new EquityPoint(frame.timestamp(), money(markedEquity)));
            previousFrame = frame;
            lastProcessedFrame = frame;
        }

        private void closeEndOfDataPositions(MarketSnapshot lastFrame) {
            for (StrategySlot slot : slots) {
                List<OpenSpread> positionsToClose = new ArrayList<>();
                for (OpenSpread position : slot.positions) {
                    Optional<BigDecimal> closeDebit = position
                            .executableCloseDebit(lastFrame);
                    if (closeDebit.isPresent()) {
                        BacktestTrade finalTrade = position.closeWithQuotes(
                                lastFrame,
                                closeDebit.get(),
                                settings.commissionPerContractPerLeg(),
                                settings.slippagePerContractPerLeg(),
                                BacktestExitReason.END_OF_DATA,
                                executionRules(slot.strategy)
                                        .waiveExitCommission(closeDebit.get())
                        );
                        trades.add(finalTrade);
                        realizedPnl = realizedPnl.add(finalTrade.netPnl());
                        positionsToClose.add(position);
                    } else {
                        addWarningOnce(warnings,
                                "One or more final open positions could not be liquidated because quotes were missing");
                    }
                }
                slot.positions.removeAll(positionsToClose);
            }
        }
    }

    private Optional<BacktestTrade> closeIfRequired(
            OptionsStrategy strategy,
            OpenSpread position,
            MarketSnapshot frame,
            MarketSnapshot previousFrame,
            BigDecimal commission,
            BigDecimal slippage
    ) {
        ExpirationCutoff cutoff = expirationSchedule.cutoff(
                position.expiration());
        if (position.isExpiredAt(frame, cutoff)) {
            if (tradingDay(frame).isAfter(cutoff.sessionDate())) {
                EstimatedSettlement estimate = estimatedSettlement(
                        cutoff, previousFrame, frame);
                return Optional.of(position.settleAtEstimatedExpiration(
                        estimate.timestamp(), estimate.underlyingPrice()));
            }
            return Optional.of(position.settleAtExpiration(frame));
        }
        if (position.executableCloseDebit(frame).isEmpty()) {
            return Optional.empty();
        }
        PositionEvaluation evaluation = strategy.evaluateOpenPosition(
                position.proposal(),
                frame
        );
        if (evaluation.action() == PositionAction.CLOSE
                || evaluation.action() == PositionAction.ROLL) {
            Optional<BigDecimal> closeDebit = evaluation.executableCloseDebit();
            if (closeDebit.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(position.closeWithQuotes(
                    frame,
                    closeDebit.get(),
                    commission,
                    slippage,
                    backtestReason(evaluation.reason()),
                    executionRules(strategy)
                            .waiveExitCommission(closeDebit.get())
            ));
        }
        return Optional.empty();
    }

    private BigDecimal unrealizedPnl(
            List<StrategySlot> slots,
            MarketSnapshot frame
    ) {
        return slots.stream()
                .flatMap(slot -> slot.positions.stream())
                .map(position -> position.markToMarketPnl(
                        frame, expirationSchedule.cutoff(
                                position.expiration())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private boolean allClosed(List<StrategySlot> slots) {
        return slots.stream().allMatch(slot -> slot.positions.isEmpty());
    }

    private boolean canOpenPosition(
            StrategySlot slot,
            MarketSnapshot frame
    ) {
        if (frame.timestamp().isBefore(slot.nextEntryAt)) {
            return false;
        }
        if (slot.positions.isEmpty()) {
            return true;
        }
        return executionRules(slot.strategy).canOpenAdditionalPosition(
                slot.positions.stream()
                        .map(OpenSpread::proposal)
                        .toList(),
                frame,
                expirationSchedule
        );
    }

    private BacktestExecutionRules executionRules(OptionsStrategy strategy) {
        return strategy instanceof BacktestExecutionRules rules
                ? rules
                : DefaultExecutionRules.INSTANCE;
    }

    private Instant laterOf(Instant first, Instant second) {
        return first.isAfter(second) ? first : second;
    }

    private EstimatedSettlement estimatedSettlement(
            ExpirationCutoff cutoff,
            MarketSnapshot previousFrame,
            MarketSnapshot nextFrame
    ) {
        Instant settlementTime = cutoff.sessionDate().atTime(cutoff.close())
                .atZone(NEW_YORK).toInstant();
        if (previousFrame == null) {
            return new EstimatedSettlement(
                    settlementTime, nextFrame.underlyingPrice());
        }
        if (tradingDay(previousFrame).equals(cutoff.sessionDate())) {
            return new EstimatedSettlement(
                    settlementTime, previousFrame.underlyingPrice());
        }
        BigDecimal midpoint = previousFrame.underlyingPrice()
                .add(nextFrame.underlyingPrice())
                .divide(BigDecimal.valueOf(2), 6, RoundingMode.HALF_UP);
        return new EstimatedSettlement(settlementTime, midpoint);
    }

    private void addWarningOnce(List<String> warnings, String warning) {
        if (!warnings.contains(warning)) {
            warnings.add(warning);
        }
    }

    private BacktestExitReason backtestReason(PositionDecisionReason reason) {
        return switch (reason) {
            case PROFIT_TARGET -> BacktestExitReason.PROFIT_TARGET;
            case STOP_LOSS -> BacktestExitReason.STOP_LOSS;
            case ROLL_TRIGGER -> BacktestExitReason.ROLL_TRIGGER;
            case EXPIRATION_WINDOW -> BacktestExitReason.EXPIRATION_WINDOW;
            case NO_EXIT_TRIGGER, MISSING_QUOTES ->
                    throw new IllegalArgumentException("Reason does not close a position: " + reason);
        };
    }

    private PortfolioSnapshot simulatedPortfolio(
            Instant timestamp,
            BigDecimal equity,
            BigDecimal dayStartEquity,
            BigDecimal monthStartEquity,
            double availableFundsPercent
    ) {
        BigDecimal availableFunds = equity
                .multiply(BigDecimal.valueOf(availableFundsPercent))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
        return new PortfolioSnapshot(
                timestamp,
                equity,
                availableFunds,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                equity.subtract(dayStartEquity),
                equity.subtract(monthStartEquity)
        );
    }

    private BacktestReport buildReport(
            BigDecimal initialCapital,
            BigDecimal realizedPnl,
            List<BacktestTrade> trades,
            List<EquityPoint> curve,
            List<String> warnings
    ) {
        BigDecimal endingCapital = initialCapital.add(realizedPnl);
        int winners = (int) trades.stream().filter(trade -> trade.netPnl().signum() > 0).count();
        int losers = (int) trades.stream().filter(trade -> trade.netPnl().signum() < 0).count();
        BigDecimal grossProfits = trades.stream()
                .map(BacktestTrade::netPnl)
                .filter(value -> value.signum() > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal grossLosses = trades.stream()
                .map(BacktestTrade::netPnl)
                .filter(value -> value.signum() < 0)
                .map(BigDecimal::abs)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal commissions = trades.stream()
                .map(BacktestTrade::commissions)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal slippage = trades.stream()
                .map(BacktestTrade::slippage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Instant startedAt = curve.get(0).timestamp();
        Instant endedAt = curve.get(curve.size() - 1).timestamp();
        long days = Math.max(1, ChronoUnit.DAYS.between(startedAt, endedAt));
        double totalReturn = endingCapital.divide(initialCapital, 10, RoundingMode.HALF_UP)
                .doubleValue() - 1.0;
        double annualized = endingCapital.signum() <= 0
                ? -1.0
                : Math.pow(endingCapital.divide(initialCapital, 10, RoundingMode.HALF_UP).doubleValue(),
                        365.25 / days) - 1.0;
        Double profitFactor = grossLosses.signum() == 0
                ? null
                : grossProfits.divide(grossLosses, 6, RoundingMode.HALF_UP).doubleValue();

        return new BacktestReport(
                startedAt,
                endedAt,
                money(initialCapital),
                money(endingCapital),
                money(realizedPnl),
                totalReturn * 100,
                annualized * 100,
                maximumDrawdown(curve) * 100,
                trades.size(),
                winners,
                losers,
                trades.isEmpty() ? 0 : winners * 100.0 / trades.size(),
                profitFactor,
                money(commissions),
                money(slippage),
                trades,
                curve,
                warnings
        );
    }

    private double maximumDrawdown(List<EquityPoint> curve) {
        double peak = Double.NEGATIVE_INFINITY;
        double maximumDrawdown = 0;
        for (EquityPoint point : curve) {
            double equity = point.equity().doubleValue();
            peak = Math.max(peak, equity);
            if (peak > 0) {
                maximumDrawdown = Math.max(maximumDrawdown, (peak - equity) / peak);
            }
        }
        return maximumDrawdown;
    }

    private void replaceLastEquityPoint(
            List<EquityPoint> curve,
            Instant timestamp,
            BigDecimal equity
    ) {
        curve.set(curve.size() - 1, new EquityPoint(timestamp, money(equity)));
    }

    private LocalDate tradingDay(MarketSnapshot frame) {
        return frame.timestamp().atZone(NEW_YORK).toLocalDate();
    }

    private BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private record EstimatedSettlement(
            Instant timestamp,
            BigDecimal underlyingPrice
    ) {
    }

    private enum DefaultExecutionRules implements BacktestExecutionRules {
        INSTANCE
    }

    private static final class StrategySlot {
        private final OptionsStrategy strategy;
        private final List<OpenSpread> positions = new ArrayList<>();
        private Instant nextEntryAt = Instant.MIN;

        private StrategySlot(OptionsStrategy strategy) {
            this.strategy = strategy;
        }
    }
}
