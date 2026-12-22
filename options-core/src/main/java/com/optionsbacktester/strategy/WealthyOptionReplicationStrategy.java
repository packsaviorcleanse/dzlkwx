package com.optionsbacktester.strategy;

import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.ExpirationCutoff;
import com.optionsbacktester.domain.ExpirationSchedule;
import com.optionsbacktester.domain.MarketFrameMode;
import com.optionsbacktester.domain.OptionQuote;
import com.optionsbacktester.domain.OptionType;
import com.optionsbacktester.domain.OrderAction;
import com.optionsbacktester.domain.PortfolioSnapshot;
import com.optionsbacktester.domain.PositionAction;
import com.optionsbacktester.domain.PositionDecisionReason;
import com.optionsbacktester.domain.PositionEvaluation;
import com.optionsbacktester.domain.StrategyEvaluation;
import com.optionsbacktester.domain.TradeLeg;
import com.optionsbacktester.domain.TradeProposal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * One independent WealthyOption position ("sleeve").
 *
 * <p>This class intentionally does not apply the application's conservative
 * VIX, event, minimum-credit, stop-loss, roll, or daily/monthly loss rules.
 * It exists only to reproduce the mechanical rules published by
 * WealthyOption. It is a research model, not an execution or risk policy.</p>
 */
public final class WealthyOptionReplicationStrategy implements OptionsStrategy,
        BacktestExecutionRules {

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    private static final double DEFAULT_SPREAD_FILL_PERCENT = 60.0;
    private static final BigDecimal FREE_CLOSE_THRESHOLD =
            new BigDecimal("0.05");
    private static final LocalTime DEFAULT_EARLIEST_ENTRY_TIME =
            LocalTime.of(9, 34);
    private static final Duration REENTRY_DELAY = Duration.ofMinutes(1);
    public static final double DEFAULT_MAXIMUM_DELTA_DEVIATION = 0.02;
    public static final double DEFAULT_MAXIMUM_RELATIVE_SPREAD = 0.50;
    public static final BigDecimal
            CALL_MAXIMUM_ABSOLUTE_PROFIT_TARGET_SPREAD =
            new BigDecimal("0.10");

    private final String strategyId;
    private final String underlying;
    private final OptionType optionType;
    private final double targetDelta;
    private final double maximumDeltaDeviation;
    private final BigDecimal maximumRelativeSpread;
    private final WoProfitTargetFillMode profitTargetFillMode;
    private final double profitTargetPercent;
    private final double allocationPercent;
    private final double assumedMoveAgainstPositionPercent;
    private final int minimumDte;
    private final int maximumDte;
    private final LocalTime earliestEntryTime;
    private final LocalTime latestEntryTimeExclusive;
    private final BigDecimal spreadFillPercent;
    private final boolean expirationOverlapEnabled;
    private long deltaRejectedEntryFrames;
    private long spreadRejectedEntryFrames;
    private long spreadRejectedProfitTargetFrames;
    private long askOnlyRejectedInferredProfitTargetFrames;
    private long exitOnlyRejectedProfitTargetFrames;
    private long directAskProfitTargetFills;
    private long inferredProfitTargetFills;
    private long absoluteSpreadQualifiedProfitTargetFills;

    public WealthyOptionReplicationStrategy(
            String strategyId,
            String underlying,
            OptionType optionType,
            double targetDelta,
            double profitTargetPercent,
            double allocationPercent,
            double assumedMoveAgainstPositionPercent,
            int minimumDte,
            int maximumDte,
            LocalTime latestEntryTime
    ) {
        this(strategyId, underlying, optionType, targetDelta,
                DEFAULT_MAXIMUM_DELTA_DEVIATION,
                DEFAULT_MAXIMUM_RELATIVE_SPREAD,
                WoProfitTargetFillMode.ASK_OR_LIQUID_60_PERCENT,
                profitTargetPercent, allocationPercent,
                assumedMoveAgainstPositionPercent,
                minimumDte, maximumDte, DEFAULT_EARLIEST_ENTRY_TIME,
                latestEntryTime, DEFAULT_SPREAD_FILL_PERCENT, true);
    }

    public WealthyOptionReplicationStrategy(
            String strategyId,
            String underlying,
            OptionType optionType,
            double targetDelta,
            double maximumDeltaDeviation,
            double maximumRelativeSpread,
            double profitTargetPercent,
            double allocationPercent,
            double assumedMoveAgainstPositionPercent,
            int minimumDte,
            int maximumDte,
            LocalTime latestEntryTime
    ) {
        this(strategyId, underlying, optionType, targetDelta,
                maximumDeltaDeviation, maximumRelativeSpread,
                WoProfitTargetFillMode.ASK_OR_LIQUID_60_PERCENT,
                profitTargetPercent, allocationPercent,
                assumedMoveAgainstPositionPercent,
                minimumDte, maximumDte, DEFAULT_EARLIEST_ENTRY_TIME,
                latestEntryTime, DEFAULT_SPREAD_FILL_PERCENT, true);
    }

    public WealthyOptionReplicationStrategy(
            String strategyId,
            String underlying,
            OptionType optionType,
            double targetDelta,
            double maximumDeltaDeviation,
            double maximumRelativeSpread,
            WoProfitTargetFillMode profitTargetFillMode,
            double profitTargetPercent,
            double allocationPercent,
            double assumedMoveAgainstPositionPercent,
            int minimumDte,
            int maximumDte,
            LocalTime latestEntryTime
    ) {
        this(strategyId, underlying, optionType, targetDelta,
                maximumDeltaDeviation, maximumRelativeSpread,
                profitTargetFillMode, profitTargetPercent, allocationPercent,
                assumedMoveAgainstPositionPercent, minimumDte, maximumDte,
                DEFAULT_EARLIEST_ENTRY_TIME, latestEntryTime,
                DEFAULT_SPREAD_FILL_PERCENT, true);
    }

    public WealthyOptionReplicationStrategy(
            String strategyId,
            String underlying,
            OptionType optionType,
            double targetDelta,
            double maximumDeltaDeviation,
            double maximumRelativeSpread,
            WoProfitTargetFillMode profitTargetFillMode,
            double profitTargetPercent,
            double allocationPercent,
            double assumedMoveAgainstPositionPercent,
            int minimumDte,
            int maximumDte,
            LocalTime earliestEntryTime,
            LocalTime latestEntryTimeExclusive,
            double spreadFillPercent,
            boolean expirationOverlapEnabled
    ) {
        this.strategyId = requireText(strategyId, "strategyId");
        this.underlying = requireText(underlying, "underlying");
        this.optionType = optionType;
        this.targetDelta = positive(targetDelta, "targetDelta");
        this.maximumDeltaDeviation = positive(
                maximumDeltaDeviation, "maximumDeltaDeviation");
        if (!Double.isFinite(maximumRelativeSpread)
                || maximumRelativeSpread <= 0
                || maximumRelativeSpread > 2) {
            throw new IllegalArgumentException(
                    "maximumRelativeSpread must be greater than 0 and at most 2");
        }
        this.maximumRelativeSpread = BigDecimal.valueOf(
                maximumRelativeSpread);
        this.profitTargetFillMode = java.util.Objects.requireNonNull(
                profitTargetFillMode, "profitTargetFillMode is required");
        this.profitTargetPercent = percentage(
                profitTargetPercent, "profitTargetPercent");
        this.allocationPercent = percentage(
                allocationPercent, "allocationPercent");
        this.assumedMoveAgainstPositionPercent = percentage(
                assumedMoveAgainstPositionPercent,
                "assumedMoveAgainstPositionPercent");
        if (minimumDte < 1 || maximumDte < minimumDte) {
            throw new IllegalArgumentException(
                    "DTE range must start at 1 and be ordered");
        }
        this.minimumDte = minimumDte;
        this.maximumDte = maximumDte;
        this.earliestEntryTime = earliestEntryTime;
        this.latestEntryTimeExclusive = latestEntryTimeExclusive;
        this.spreadFillPercent = BigDecimal.valueOf(
                percentage(spreadFillPercent, "spreadFillPercent"));
        this.expirationOverlapEnabled = expirationOverlapEnabled;
    }

    @Override
    public StrategyEvaluation evaluate(
            MarketSnapshot market,
            PortfolioSnapshot portfolio
    ) {
        if (market.mode() == MarketFrameMode.EXIT_ONLY) {
            return StrategyEvaluation.skipped(
                    "Recovered exit-only frame cannot open a position");
        }
        LocalTime marketTime = market.timestamp()
                .atZone(NEW_YORK).toLocalTime();
        if (earliestEntryTime != null
                && marketTime.isBefore(earliestEntryTime)) {
            return StrategyEvaluation.skipped(
                    "This sleeve does not open before " + earliestEntryTime
                            + " New York time");
        }
        if (latestEntryTimeExclusive != null
                && !marketTime.isBefore(latestEntryTimeExclusive)) {
            return StrategyEvaluation.skipped(
                    "This sleeve only opens before "
                            + latestEntryTimeExclusive
                            + " New York time");
        }

        LocalDate tradingDate = market.timestamp()
                .atZone(NEW_YORK).toLocalDate();
        Optional<LocalDate> nearestExpiration = market.optionChain().stream()
                .filter(quote -> eligibleContract(quote, tradingDate))
                .map(quote -> quote.contract().expiration())
                .min(LocalDate::compareTo);
        if (nearestExpiration.isEmpty()) {
            return StrategyEvaluation.skipped(
                    "No eligible 1-4 DTE contract is available");
        }

        Optional<OptionQuote> selected = market.optionChain().stream()
                .filter(quote -> eligibleContract(quote, tradingDate))
                .filter(quote -> quote.contract().expiration()
                        .equals(nearestExpiration.orElseThrow()))
                .min(Comparator
                        .comparingDouble(this::deltaDistance)
                        .thenComparing(OptionQuote::bid,
                                Comparator.reverseOrder()));
        if (selected.isEmpty()) {
            return StrategyEvaluation.skipped(
                    "No contract is available near the target delta");
        }

        OptionQuote quote = selected.orElseThrow();
        boolean deltaRejected = deltaDistance(quote)
                > maximumDeltaDeviation;
        boolean spreadRejected = !hasAcceptableRelativeSpread(quote);
        if (deltaRejected || spreadRejected) {
            if (deltaRejected) {
                deltaRejectedEntryFrames++;
            }
            if (spreadRejected) {
                spreadRejectedEntryFrames++;
            }
            return StrategyEvaluation.skipped(rejectionReason(
                    deltaRejected, spreadRejected));
        }
        BigDecimal entryCredit = sellFillAtSpreadPercent(quote);
        BigDecimal assumedLossPerContract = quote.contract().strike()
                .multiply(BigDecimal.valueOf(
                        assumedMoveAgainstPositionPercent))
                .divide(ONE_HUNDRED, 8, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(
                        quote.contract().multiplier()));
        BigDecimal allocation = portfolio.netLiquidation()
                .multiply(BigDecimal.valueOf(allocationPercent))
                .divide(ONE_HUNDRED, 8, RoundingMode.DOWN);
        int quantity = allocation.divide(
                        assumedLossPerContract, 0, RoundingMode.HALF_UP)
                .min(BigDecimal.valueOf(Integer.MAX_VALUE))
                .intValue();
        if (quantity < 1) {
            return StrategyEvaluation.skipped(
                    "Portfolio allocation is insufficient for one contract; "
                            + "required assumed risk is $"
                            + assumedLossPerContract.setScale(
                                    2, RoundingMode.HALF_UP));
        }

        BigDecimal targetProfit = entryCredit
                .multiply(BigDecimal.valueOf(
                        quote.contract().multiplier()))
                .multiply(BigDecimal.valueOf(quantity))
                .multiply(BigDecimal.valueOf(profitTargetPercent))
                .divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
        return StrategyEvaluation.proposed(new TradeProposal(
                strategyId,
                market.timestamp(),
                List.of(new TradeLeg(
                        OrderAction.SELL,
                        quote.contract(),
                        entryCredit
                )),
                quantity,
                entryCredit,
                assumedLossPerContract
                        .multiply(BigDecimal.valueOf(quantity))
                        .setScale(2, RoundingMode.HALF_UP),
                targetProfit,
                "WealthyOption research replication: nearest eligible "
                        + "expiration, target delta and 20% assumed-risk sizing"
        ));
    }

    @Override
    public PositionEvaluation evaluateOpenPosition(
            TradeProposal position,
            MarketSnapshot market
    ) {
        var shortLeg = position.legs().stream()
                .filter(leg -> leg.action() == OrderAction.SELL)
                .findFirst()
                .orElseThrow();
        Optional<OptionQuote> quote = market.optionChain().stream()
                .filter(candidate -> candidate.contract()
                        .equals(shortLeg.contract()))
                .findFirst();
        if (quote.isEmpty()) {
            return PositionEvaluation.missingQuotes();
        }
        OptionQuote observedQuote = quote.orElseThrow();
        if (observedQuote.ask().signum() <= 0) {
            return PositionEvaluation.missingQuotes();
        }

        BigDecimal limitDebit = position.creditPerSpread()
                .multiply(BigDecimal.valueOf(
                        100.0 - profitTargetPercent))
                .divide(ONE_HUNDRED, 4, RoundingMode.HALF_UP);
        BigDecimal modeledExitDebit = buyFillAtSpreadPercent(observedQuote);
        BigDecimal pnl = position.creditPerSpread()
                .subtract(modeledExitDebit)
                .multiply(BigDecimal.valueOf(
                        shortLeg.contract().multiplier()))
                .multiply(BigDecimal.valueOf(position.quantity()))
                .setScale(2, RoundingMode.HALF_UP);
        boolean askMakesLimitDirectlyMarketable = observedQuote.ask()
                .compareTo(limitDebit) <= 0;
        boolean modeledDebitReachesLimit = modeledExitDebit
                .compareTo(limitDebit) <= 0;
        if (market.mode() == MarketFrameMode.EXIT_ONLY) {
            if (askMakesLimitDirectlyMarketable
                    || modeledDebitReachesLimit) {
                exitOnlyRejectedProfitTargetFrames++;
            }
            return rejectedProfitTargetObservation(
                    position, shortLeg.contract().multiplier(),
                    observedQuote.ask(),
                    "Recovered exit-only opening frame cannot prove a profit-target fill"
            );
        }
        if (askMakesLimitDirectlyMarketable) {
            directAskProfitTargetFills++;
            return profitTargetClose(
                    position, shortLeg.contract().multiplier(), limitDebit,
                    "Persistent GTC buy-to-close limit was directly marketable at the observed ask"
            );
        }
        if (modeledDebitReachesLimit) {
            if (profitTargetFillMode == WoProfitTargetFillMode.ASK_ONLY) {
                askOnlyRejectedInferredProfitTargetFrames++;
                return rejectedProfitTargetObservation(
                        position, shortLeg.contract().multiplier(),
                        observedQuote.ask(),
                        "Profit-target observation rejected because ASK_ONLY requires the observed ask to reach the GTC limit"
                );
            }
            boolean relativeSpreadAccepted =
                    hasAcceptableRelativeSpread(observedQuote);
            boolean absoluteCallSpreadAccepted =
                    hasAcceptableAbsoluteCallProfitTargetSpread(observedQuote);
            if (!relativeSpreadAccepted && !absoluteCallSpreadAccepted) {
                spreadRejectedProfitTargetFrames++;
                return rejectedProfitTargetObservation(
                        position, shortLeg.contract().multiplier(),
                        observedQuote.ask(),
                        "Profit-target observation rejected because its relative bid/ask spread exceeds the configured limit"
                );
            }
            if (!relativeSpreadAccepted && absoluteCallSpreadAccepted) {
                absoluteSpreadQualifiedProfitTargetFills++;
            }
            inferredProfitTargetFills++;
            return profitTargetClose(
                    position, shortLeg.contract().multiplier(), limitDebit,
                    "Persistent GTC buy-to-close limit was inferred as marketable from a liquidity-qualified spread observation"
            );
        }
        return new PositionEvaluation(
                PositionAction.HOLD,
                PositionDecisionReason.NO_EXIT_TRIGGER,
                Optional.of(modeledExitDebit),
                Optional.of(pnl),
                "Losing or incomplete-profit position is held to expiration"
        );
    }

    private PositionEvaluation rejectedProfitTargetObservation(
            TradeProposal position,
            int multiplier,
            BigDecimal observedAsk,
            String description
    ) {
        BigDecimal askPnl = position.creditPerSpread()
                .subtract(observedAsk)
                .multiply(BigDecimal.valueOf(multiplier))
                .multiply(BigDecimal.valueOf(position.quantity()))
                .setScale(2, RoundingMode.HALF_UP);
        return new PositionEvaluation(
                PositionAction.HOLD,
                PositionDecisionReason.NO_EXIT_TRIGGER,
                Optional.of(observedAsk),
                Optional.of(askPnl),
                description
        );
    }

    private PositionEvaluation profitTargetClose(
            TradeProposal position,
            int multiplier,
            BigDecimal limitDebit,
            String description
    ) {
        BigDecimal limitPnl = position.creditPerSpread()
                .subtract(limitDebit)
                .multiply(BigDecimal.valueOf(multiplier))
                .multiply(BigDecimal.valueOf(position.quantity()))
                .setScale(2, RoundingMode.HALF_UP);
        return new PositionEvaluation(
                PositionAction.CLOSE,
                PositionDecisionReason.PROFIT_TARGET,
                Optional.of(limitDebit),
                Optional.of(limitPnl),
                description
        );
    }

    private boolean eligibleContract(OptionQuote quote, LocalDate tradingDate) {
        if (!quote.contract().symbol().equalsIgnoreCase(underlying)
                || quote.contract().type() != optionType
                || quote.bid().signum() <= 0
                || quote.ask().compareTo(quote.bid()) < 0) {
            return false;
        }
        long dte = ChronoUnit.DAYS.between(
                tradingDate, quote.contract().expiration());
        if (dte < minimumDte || dte > maximumDte) {
            return false;
        }
        return optionType == OptionType.PUT
                ? quote.contract().strike()
                        .compareTo(quote.underlyingPrice()) < 0
                : quote.contract().strike()
                        .compareTo(quote.underlyingPrice()) > 0;
    }

    private double deltaDistance(OptionQuote quote) {
        return Math.abs(quote.delta().abs().doubleValue() - targetDelta);
    }

    private boolean hasAcceptableRelativeSpread(OptionQuote quote) {
        BigDecimal quoteSum = quote.ask().add(quote.bid());
        if (quoteSum.signum() <= 0) {
            return false;
        }
        BigDecimal relativeSpread = quote.ask().subtract(quote.bid())
                .multiply(BigDecimal.valueOf(2))
                .divide(quoteSum, 8, RoundingMode.HALF_UP);
        return relativeSpread.compareTo(maximumRelativeSpread) <= 0;
    }

    private boolean hasAcceptableAbsoluteCallProfitTargetSpread(
            OptionQuote quote
    ) {
        return optionType == OptionType.CALL
                && quote.ask().subtract(quote.bid()).compareTo(
                        CALL_MAXIMUM_ABSOLUTE_PROFIT_TARGET_SPREAD) <= 0;
    }

    private String rejectionReason(
            boolean deltaRejected,
            boolean spreadRejected
    ) {
        if (deltaRejected && spreadRejected) {
            return "Selected contract exceeds both the maximum target-delta deviation and relative-spread limit";
        }
        if (deltaRejected) {
            return "Selected contract is farther from the target delta than the configured maximum deviation";
        }
        return "Selected contract exceeds the configured maximum relative bid/ask spread";
    }

    public long deltaRejectedEntryFrames() {
        return deltaRejectedEntryFrames;
    }

    public long spreadRejectedEntryFrames() {
        return spreadRejectedEntryFrames;
    }

    public long spreadRejectedProfitTargetFrames() {
        return spreadRejectedProfitTargetFrames;
    }

    public long askOnlyRejectedInferredProfitTargetFrames() {
        return askOnlyRejectedInferredProfitTargetFrames;
    }

    public long exitOnlyRejectedProfitTargetFrames() {
        return exitOnlyRejectedProfitTargetFrames;
    }

    public long directAskProfitTargetFills() {
        return directAskProfitTargetFills;
    }

    public long inferredProfitTargetFills() {
        return inferredProfitTargetFills;
    }

    public long absoluteSpreadQualifiedProfitTargetFills() {
        return absoluteSpreadQualifiedProfitTargetFills;
    }

    @Override
    public Duration minimumReentryDelay() {
        return REENTRY_DELAY;
    }

    @Override
    public boolean canOpenAdditionalPosition(
            List<TradeProposal> openPositions,
            MarketSnapshot market
    ) {
        return canOpenAdditionalPosition(
                openPositions,
                market,
                expiration -> new ExpirationCutoff(
                        expiration, market.sessionClose()));
    }

    @Override
    public boolean canOpenAdditionalPosition(
            List<TradeProposal> openPositions,
            MarketSnapshot market,
            ExpirationSchedule expirationSchedule
    ) {
        if (!expirationOverlapEnabled || openPositions.size() != 1) {
            return false;
        }
        var marketDateTime = market.timestamp().atZone(NEW_YORK);
        TradeProposal current = openPositions.get(0);
        LocalDate expiration = current.legs().stream()
                .filter(leg -> leg.action() == OrderAction.SELL)
                .findFirst()
                .orElseThrow()
                .contract()
                .expiration();
        ExpirationCutoff cutoff = expirationSchedule.cutoff(expiration);
        LocalTime expirationClose = cutoff.close();
        LocalTime overlapStart = expirationClose.minusMinutes(10);
        return cutoff.sessionDate().equals(marketDateTime.toLocalDate())
                && !marketDateTime.toLocalTime().isBefore(overlapStart)
                && marketDateTime.toLocalTime().isBefore(expirationClose);
    }

    @Override
    public boolean waiveExitCommission(BigDecimal closeDebitPerContract) {
        return closeDebitPerContract.compareTo(FREE_CLOSE_THRESHOLD) <= 0;
    }

    private BigDecimal sellFillAtSpreadPercent(OptionQuote quote) {
        BigDecimal spread = quote.ask().subtract(quote.bid());
        return quote.ask().subtract(
                        spread.multiply(spreadFillPercent)
                                .divide(ONE_HUNDRED, 8,
                                        RoundingMode.HALF_UP))
                .setScale(4, RoundingMode.HALF_UP);
    }

    private BigDecimal buyFillAtSpreadPercent(OptionQuote quote) {
        BigDecimal spread = quote.ask().subtract(quote.bid());
        return quote.bid().add(
                        spread.multiply(spreadFillPercent)
                                .divide(ONE_HUNDRED, 8,
                                        RoundingMode.HALF_UP))
                .setScale(4, RoundingMode.HALF_UP);
    }

    private String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value;
    }

    private double positive(double value, String name) {
        if (!Double.isFinite(value) || value <= 0 || value > 1) {
            throw new IllegalArgumentException(
                    name + " must be greater than 0 and at most 1");
        }
        return value;
    }

    private double percentage(double value, String name) {
        if (!Double.isFinite(value) || value <= 0 || value > 100) {
            throw new IllegalArgumentException(
                    name + " must be greater than 0 and at most 100");
        }
        return value;
    }
}
