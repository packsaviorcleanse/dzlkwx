// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.strategy;

import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.OptionContract;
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
import com.optionsbacktester.risk.RiskAssessment;
import com.optionsbacktester.risk.RiskEngine;
import com.optionsbacktester.risk.RiskPolicy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Defined-risk adaptation of the ERN overnight put. The short put keeps
 * the existing premium/delta/IV selection rules and a lower put with the same
 * expiration caps the loss at the configured spread width.
 */
public final class EarlyRetirementNowPutSpreadStrategy implements
        OptionsStrategy, BacktestExecutionRules {

    public static final String STRATEGY_ID =
            "EARLY_RETIREMENT_NOW_PUT_SPREAD_1DTE";

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final LocalTime ENTRY_START = LocalTime.of(15, 30);
    private static final LocalTime ENTRY_END = LocalTime.of(16, 0);
    private final String underlying;
    private final BigDecimal targetPremium;
    private final double targetDelta;
    private final double maximumDelta;
    private final double targetIvToVixRatio;
    private final BigDecimal minimumShortCredit;
    private final double minimumIvToVixRatio;
    private final boolean safetyEnabled;
    private final BigDecimal spreadWidthPoints;
    private final BigDecimal minimumNetCredit;
    private final double stopLossPremiumMultiple;
    private final int stopLimitOffsetTicks;
    private final BigDecimal optionTickSize;
    private final RiskPolicy riskPolicy;
    private final RiskEngine riskEngine;
    private final Set<OptionContract> triggeredStopLimits = new HashSet<>();
    private LocalDate lastEntryDate;

    public EarlyRetirementNowPutSpreadStrategy(
            String underlying,
            BigDecimal targetPremium,
            double targetDelta,
            double maximumDelta,
            double targetIvToVixRatio,
            BigDecimal minimumShortCredit,
            double minimumIvToVixRatio,
            boolean safetyEnabled,
            BigDecimal spreadWidthPoints,
            BigDecimal minimumNetCredit,
            double stopLossPremiumMultiple,
            int stopLimitOffsetTicks,
            BigDecimal optionTickSize,
            RiskPolicy riskPolicy,
            RiskEngine riskEngine
    ) {
        if (underlying == null || underlying.isBlank()) {
            throw new IllegalArgumentException("underlying is required");
        }
        requirePositive(targetPremium, "targetPremium");
        if (!positive(targetDelta) || targetDelta > maximumDelta
                || maximumDelta > 1) {
            throw new IllegalArgumentException(
                    "target and maximum delta are invalid");
        }
        if (!positive(targetIvToVixRatio)) {
            throw new IllegalArgumentException(
                    "targetIvToVixRatio must be positive");
        }
        if (minimumShortCredit == null || minimumShortCredit.signum() < 0) {
            throw new IllegalArgumentException(
                    "minimumShortCredit cannot be negative");
        }
        if (!Double.isFinite(minimumIvToVixRatio)
                || minimumIvToVixRatio < 0
                || minimumIvToVixRatio > targetIvToVixRatio) {
            throw new IllegalArgumentException(
                    "minimumIvToVixRatio is invalid");
        }
        requirePositive(spreadWidthPoints, "spreadWidthPoints");
        requirePositive(minimumNetCredit, "minimumNetCredit");
        if (minimumNetCredit.compareTo(spreadWidthPoints) >= 0) {
            throw new IllegalArgumentException(
                    "minimumNetCredit must be below spreadWidthPoints");
        }
        if (!positive(stopLossPremiumMultiple)) {
            throw new IllegalArgumentException(
                    "stopLossPremiumMultiple must be positive");
        }
        if (stopLimitOffsetTicks < 1) {
            throw new IllegalArgumentException(
                    "stopLimitOffsetTicks must be positive");
        }
        if (optionTickSize == null || optionTickSize.signum() <= 0) {
            throw new IllegalArgumentException("optionTickSize must be positive");
        }
        this.underlying = underlying.toUpperCase();
        this.targetPremium = targetPremium;
        this.targetDelta = targetDelta;
        this.maximumDelta = maximumDelta;
        this.targetIvToVixRatio = targetIvToVixRatio;
        this.minimumShortCredit = minimumShortCredit;
        this.minimumIvToVixRatio = minimumIvToVixRatio;
        this.safetyEnabled = safetyEnabled;
        this.spreadWidthPoints = spreadWidthPoints;
        this.minimumNetCredit = minimumNetCredit;
        this.stopLossPremiumMultiple = stopLossPremiumMultiple;
        this.stopLimitOffsetTicks = stopLimitOffsetTicks;
        this.optionTickSize = optionTickSize;
        this.riskPolicy = java.util.Objects.requireNonNull(
                riskPolicy, "riskPolicy is required");
        this.riskEngine = java.util.Objects.requireNonNull(
                riskEngine, "riskEngine is required");
    }

    @Override
    public StrategyEvaluation evaluate(
            MarketSnapshot market,
            PortfolioSnapshot portfolio
    ) {
        if (!market.underlying().equalsIgnoreCase(underlying)) {
            return StrategyEvaluation.skipped(
                    "Market snapshot underlying does not match the ERN spread strategy");
        }
        if (market.eventRisk().blocksNewPositions()) {
            return StrategyEvaluation.skipped("Blocked by critical event risk");
        }
        LocalTime marketTime = market.timestamp().atZone(NEW_YORK).toLocalTime();
        LocalDate tradingDate = market.timestamp().atZone(NEW_YORK).toLocalDate();
        if (!inWindow(marketTime, ENTRY_START, ENTRY_END)) {
            return StrategyEvaluation.skipped(
                    "Outside the ERN spread entry window");
        }
        if (tradingDate.equals(lastEntryDate)) {
            return StrategyEvaluation.skipped(
                    "The ERN spread already entered today");
        }

        Optional<LocalDate> expiration = market.optionChain().stream()
                .filter(quote -> baseEligibleShort(
                        quote, market, tradingDate))
                .map(quote -> quote.contract().expiration())
                .min(LocalDate::compareTo);
        if (expiration.isEmpty()) {
            return StrategyEvaluation.skipped(
                    "No eligible next-expiration " + underlying
                            + " put is available");
        }

        Optional<SpreadCandidate> selected = market.optionChain().stream()
                .filter(quote -> eligibleShort(
                        quote, market, tradingDate))
                .filter(quote -> quote.contract().expiration()
                        .equals(expiration.orElseThrow()))
                .map(shortPut -> spreadCandidate(shortPut, market))
                .flatMap(Optional::stream)
                .filter(candidate -> candidate.netCredit()
                        .compareTo(minimumNetCredit) >= 0)
                .min(selectionComparator(market));
        if (selected.isEmpty()) {
            return StrategyEvaluation.skipped(
                    "No " + underlying
                            + " put spread matches the ERN selection, width and net-credit rules");
        }

        SpreadCandidate spread = selected.orElseThrow();
        int multiplier = spread.shortPut().contract().multiplier();
        BigDecimal maximumLossPerSpread = spreadWidthPoints
                .subtract(spread.netCredit())
                .multiply(BigDecimal.valueOf(multiplier))
                .setScale(2, RoundingMode.HALF_UP);
        RiskAssessment assessment = riskEngine.assessDefinedRiskTrade(
                portfolio, market.eventRisk(), maximumLossPerSpread,
                riskPolicy);
        if (!assessment.allowed()) {
            return StrategyEvaluation.skipped(
                    String.join("; ", assessment.reasons()));
        }

        int quantity = assessment.maximumQuantity();
        BigDecimal totalCredit = spread.netCredit()
                .multiply(BigDecimal.valueOf(multiplier))
                .multiply(BigDecimal.valueOf(quantity))
                .setScale(2, RoundingMode.HALF_UP);
        lastEntryDate = tradingDate;
        return StrategyEvaluation.proposed(new TradeProposal(
                STRATEGY_ID,
                market.timestamp(),
                List.of(
                        new TradeLeg(OrderAction.SELL,
                                spread.shortPut().contract(),
                                spread.shortPut().bid()),
                        new TradeLeg(OrderAction.BUY,
                                spread.longPut().contract(),
                                spread.longPut().ask())
                ),
                quantity,
                spread.netCredit(),
                maximumLossPerSpread.multiply(BigDecimal.valueOf(quantity)),
                totalCredit,
                "ERN defined-risk overnight " + underlying + " put spread; width="
                        + spreadWidthPoints.toPlainString()
                        + ", net credit="
                        + spread.netCredit().toPlainString()
                        + ", maximum loss per spread=$"
                        + maximumLossPerSpread.toPlainString()
        ));
    }

    @Override
    public PositionEvaluation evaluateOpenPosition(
            TradeProposal position,
            MarketSnapshot market
    ) {
        TradeLeg shortLeg = leg(position, OrderAction.SELL);
        TradeLeg longLeg = leg(position, OrderAction.BUY);
        Optional<OptionQuote> shortQuote = quote(
                market, shortLeg.contract());
        Optional<OptionQuote> longQuote = quote(
                market, longLeg.contract());
        if (shortQuote.isEmpty() || longQuote.isEmpty()) {
            return PositionEvaluation.missingQuotes();
        }

        BigDecimal shortAsk = shortQuote.orElseThrow().ask();
        BigDecimal longBid = longQuote.orElseThrow().bid();
        BigDecimal observedSpreadDebit = spreadDebit(shortAsk, longBid);
        BigDecimal stopDebit = shortLeg.referencePrice().multiply(
                BigDecimal.valueOf(stopLossPremiumMultiple));
        BigDecimal shortLimitDebit = stopDebit.add(
                optionTickSize.multiply(
                        BigDecimal.valueOf(stopLimitOffsetTicks)));
        OptionContract shortContract = shortLeg.contract();
        boolean previouslyTriggered = triggeredStopLimits.contains(
                shortContract);
        if (shortAsk.compareTo(stopDebit) >= 0) {
            triggeredStopLimits.add(shortContract);
        }
        if (triggeredStopLimits.contains(shortContract)) {
            if (shortAsk.compareTo(shortLimitDebit) > 0) {
                return new PositionEvaluation(
                        PositionAction.HOLD,
                        PositionDecisionReason.NO_EXIT_TRIGGER,
                        Optional.of(observedSpreadDebit),
                        Optional.of(pnl(position, observedSpreadDebit)),
                        "ERN spread stop-limit is active but the short ask "
                                + shortAsk.toPlainString()
                                + " is above its limit "
                                + shortLimitDebit.toPlainString());
            }
            BigDecimal executionDebit = previouslyTriggered
                    ? spreadDebit(shortLimitDebit, longBid)
                    : observedSpreadDebit;
            triggeredStopLimits.remove(shortContract);
            return new PositionEvaluation(
                    PositionAction.CLOSE,
                    PositionDecisionReason.STOP_LOSS,
                    Optional.of(executionDebit),
                    Optional.of(pnl(position, executionDebit)),
                    "ERN " + underlying + " put spread stop-limit filled"
                            + (previouslyTriggered
                            ? "; short leg conservatively filled at its limit"
                            : ""));
        }
        return new PositionEvaluation(
                PositionAction.HOLD,
                PositionDecisionReason.NO_EXIT_TRIGGER,
                Optional.of(observedSpreadDebit),
                Optional.of(pnl(position, observedSpreadDebit)),
                "Hold the ERN " + underlying
                        + " put spread to settlement unless the short-leg stop is observed");
    }

    private Optional<SpreadCandidate> spreadCandidate(
            OptionQuote shortPut,
            MarketSnapshot market
    ) {
        BigDecimal longStrike = shortPut.contract().strike()
                .subtract(spreadWidthPoints);
        return market.optionChain().stream()
                .filter(candidate -> candidate.contract().symbol()
                        .equalsIgnoreCase(underlying))
                .filter(candidate -> candidate.contract().type()
                        == OptionType.PUT)
                .filter(candidate -> candidate.contract().expiration()
                        .equals(shortPut.contract().expiration()))
                .filter(candidate -> candidate.contract().strike()
                        .compareTo(longStrike) == 0)
                .filter(candidate -> candidate.bid().signum() >= 0)
                .filter(candidate -> candidate.ask()
                        .compareTo(candidate.bid()) >= 0)
                .findFirst()
                .map(longPut -> new SpreadCandidate(
                        shortPut,
                        longPut,
                        shortPut.bid().subtract(longPut.ask())
                ));
    }

    private boolean eligibleShort(
            OptionQuote quote,
            MarketSnapshot market,
            LocalDate tradingDate
    ) {
        return baseEligibleShort(quote, market, tradingDate)
                && quote.delta().abs().doubleValue() <= maximumDelta
                && (!safetyEnabled || quote.bid()
                        .compareTo(minimumShortCredit) >= 0)
                && (!safetyEnabled || ivToVixRatio(quote, market)
                        .compareTo(BigDecimal.valueOf(
                                minimumIvToVixRatio)) >= 0);
    }

    private boolean baseEligibleShort(
            OptionQuote quote,
            MarketSnapshot market,
            LocalDate tradingDate
    ) {
        return quote.contract().symbol().equalsIgnoreCase(underlying)
                && quote.contract().type() == OptionType.PUT
                && quote.contract().expiration().isAfter(tradingDate)
                && quote.contract().strike()
                        .compareTo(market.underlyingPrice()) < 0
                && quote.bid().signum() > 0
                && quote.ask().compareTo(quote.bid()) >= 0
                && quote.delta().abs().signum() > 0;
    }

    private Comparator<SpreadCandidate> selectionComparator(
            MarketSnapshot market
    ) {
        if (safetyEnabled) {
            return Comparator
                    .comparing((SpreadCandidate candidate) ->
                            selectionScore(candidate.shortPut(), market))
                    .thenComparing(SpreadCandidate::netCredit,
                            Comparator.reverseOrder());
        }
        return Comparator
                .comparing((SpreadCandidate candidate) ->
                        candidate.shortPut().bid()
                                .subtract(targetPremium).abs())
                .thenComparing(candidate -> candidate.shortPut().delta().abs()
                        .subtract(BigDecimal.valueOf(targetDelta)).abs())
                .thenComparing(candidate -> ivToVixRatio(
                                candidate.shortPut(), market)
                        .subtract(BigDecimal.valueOf(
                                targetIvToVixRatio)).abs())
                .thenComparing(SpreadCandidate::netCredit,
                        Comparator.reverseOrder());
    }

    private BigDecimal selectionScore(
            OptionQuote quote,
            MarketSnapshot market
    ) {
        return normalizedDistance(quote.bid(), targetPremium)
                .add(normalizedDistance(
                        quote.delta().abs(),
                        BigDecimal.valueOf(targetDelta)))
                .add(normalizedDistance(
                        ivToVixRatio(quote, market),
                        BigDecimal.valueOf(targetIvToVixRatio)));
    }

    private BigDecimal normalizedDistance(
            BigDecimal value,
            BigDecimal target
    ) {
        return value.subtract(target).abs()
                .divide(target, 8, RoundingMode.HALF_UP);
    }

    private BigDecimal ivToVixRatio(
            OptionQuote quote,
            MarketSnapshot market
    ) {
        if (market.vix().signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return quote.impliedVolatility()
                .multiply(BigDecimal.valueOf(100))
                .divide(market.vix(), 8, RoundingMode.HALF_UP);
    }

    private BigDecimal spreadDebit(
            BigDecimal shortDebit,
            BigDecimal longCredit
    ) {
        return shortDebit.subtract(longCredit)
                .max(BigDecimal.ZERO)
                .min(spreadWidthPoints);
    }

    private BigDecimal pnl(
            TradeProposal position,
            BigDecimal closeDebit
    ) {
        int multiplier = leg(position, OrderAction.SELL)
                .contract().multiplier();
        return position.creditPerSpread().subtract(closeDebit)
                .multiply(BigDecimal.valueOf(multiplier))
                .multiply(BigDecimal.valueOf(position.quantity()))
                .setScale(2, RoundingMode.HALF_UP);
    }

    private TradeLeg leg(
            TradeProposal position,
            OrderAction action
    ) {
        return position.legs().stream()
                .filter(candidate -> candidate.action() == action)
                .findFirst()
                .orElseThrow();
    }

    private Optional<OptionQuote> quote(
            MarketSnapshot market,
            OptionContract contract
    ) {
        return market.optionChain().stream()
                .filter(candidate -> candidate.contract().equals(contract))
                .findFirst();
    }

    private boolean inWindow(
            LocalTime value,
            LocalTime start,
            LocalTime end
    ) {
        return !value.isBefore(start) && !value.isAfter(end);
    }

    private static void requirePositive(
            BigDecimal value,
            String field
    ) {
        if (value == null || value.signum() <= 0) {
            throw new IllegalArgumentException(field + " must be positive");
        }
    }

    private static boolean positive(double value) {
        return Double.isFinite(value) && value > 0;
    }

    private record SpreadCandidate(
            OptionQuote shortPut,
            OptionQuote longPut,
            BigDecimal netCredit
    ) {
    }
}
