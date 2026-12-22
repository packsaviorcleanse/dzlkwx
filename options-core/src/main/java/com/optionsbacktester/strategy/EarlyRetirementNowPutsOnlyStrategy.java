// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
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
import com.optionsbacktester.risk.NakedPutMarginEstimator;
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
 * Mechanical puts-only approximation of the modern Early Retirement Now
 * strategy. It combines the core overnight next-expiration put with one
 * optional same-day put near the open. Calls and tactical long-DTE trades are
 * deliberately excluded.
 */
public final class EarlyRetirementNowPutsOnlyStrategy implements
        OptionsStrategy, BacktestExecutionRules {

    public static final String OVERNIGHT_STRATEGY_ID =
            "EARLY_RETIREMENT_NOW_PUTS_ONLY_1DTE";
    public static final String ZERO_DTE_STRATEGY_ID =
            "EARLY_RETIREMENT_NOW_PUTS_ONLY_0DTE";

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final LocalTime ZERO_DTE_ENTRY_START = LocalTime.of(9, 30);
    private static final LocalTime ZERO_DTE_ENTRY_END = LocalTime.of(10, 0);
    private static final LocalTime OVERNIGHT_ENTRY_START = LocalTime.of(15, 30);
    private static final LocalTime OVERNIGHT_ENTRY_END = LocalTime.of(16, 0);
    private static final double OVERNIGHT_DANGER_DELTA = 0.10;
    private static final BigDecimal OVERNIGHT_DANGER_PREMIUM_MULTIPLE =
            BigDecimal.valueOf(5);

    private final String underlying;
    private final ErnPutMode mode;
    private final PutSleeveSettings overnight;
    private final PutSleeveSettings zeroDte;
    private final PutSleeveExecutionSettings overnightExecution;
    private final PutSleeveExecutionSettings zeroDteExecution;
    private final BigDecimal optionTickSize;
    private final double marginStressPercent;
    private final double marginFloorPercent;
    private final RiskPolicy riskPolicy;
    private final RiskEngine riskEngine;
    private final NakedPutMarginEstimator marginEstimator;
    private final Set<OptionContract> triggeredStopLimits = new HashSet<>();
    private LocalDate lastOvernightEntryDate;
    private LocalDate lastZeroDteEntryDate;
    private LocalDate zeroDteBlockedDate;

    public EarlyRetirementNowPutsOnlyStrategy(
            String underlying,
            PutSleeveSettings overnight,
            PutSleeveSettings zeroDte,
            double stopLossPremiumMultiple,
            int stopLimitOffsetTicks,
            BigDecimal optionTickSize,
            double marginStressPercent,
            double marginFloorPercent,
            RiskPolicy riskPolicy,
            RiskEngine riskEngine
    ) {
        this(underlying, ErnPutMode.BOTH, overnight, zeroDte,
                new PutSleeveExecutionSettings(
                        BigDecimal.ZERO, 0, stopLossPremiumMultiple,
                        stopLimitOffsetTicks, false),
                new PutSleeveExecutionSettings(
                        BigDecimal.ZERO, 0, stopLossPremiumMultiple,
                        stopLimitOffsetTicks, false),
                optionTickSize, marginStressPercent, marginFloorPercent, riskPolicy,
                riskEngine);
    }

    public EarlyRetirementNowPutsOnlyStrategy(
            String underlying,
            ErnPutMode mode,
            PutSleeveSettings overnight,
            PutSleeveSettings zeroDte,
            PutSleeveExecutionSettings overnightExecution,
            PutSleeveExecutionSettings zeroDteExecution,
            BigDecimal optionTickSize,
            double marginStressPercent,
            double marginFloorPercent,
            RiskPolicy riskPolicy,
            RiskEngine riskEngine
    ) {
        if (underlying == null || underlying.isBlank()) {
            throw new IllegalArgumentException("underlying is required");
        }
        this.underlying = underlying;
        this.mode = java.util.Objects.requireNonNull(
                mode, "ERN put mode is required");
        this.overnight = java.util.Objects.requireNonNull(
                overnight, "overnight settings are required");
        this.zeroDte = java.util.Objects.requireNonNull(
                zeroDte, "zero-DTE settings are required");
        this.overnightExecution = java.util.Objects.requireNonNull(
                overnightExecution, "overnight execution settings are required");
        this.zeroDteExecution = java.util.Objects.requireNonNull(
                zeroDteExecution, "zero-DTE execution settings are required");
        if (optionTickSize == null || optionTickSize.signum() <= 0) {
            throw new IllegalArgumentException("optionTickSize must be positive");
        }
        this.optionTickSize = optionTickSize;
        this.marginStressPercent = marginStressPercent;
        this.marginFloorPercent = marginFloorPercent;
        this.riskPolicy = java.util.Objects.requireNonNull(
                riskPolicy, "riskPolicy is required");
        this.riskEngine = java.util.Objects.requireNonNull(
                riskEngine, "riskEngine is required");
        this.marginEstimator = new NakedPutMarginEstimator();
    }

    @Override
    public StrategyEvaluation evaluate(
            MarketSnapshot market,
            PortfolioSnapshot portfolio
    ) {
        if (!market.underlying().equalsIgnoreCase(underlying)) {
            return StrategyEvaluation.skipped(
                    "Market snapshot underlying does not match the ERN strategy");
        }
        if (market.eventRisk().blocksNewPositions()) {
            return StrategyEvaluation.skipped("Blocked by critical event risk");
        }

        LocalTime marketTime = market.timestamp().atZone(NEW_YORK).toLocalTime();
        LocalDate tradingDate = market.timestamp().atZone(NEW_YORK).toLocalDate();
        Sleeve sleeve = sleeveAt(marketTime);
        if (sleeve == null) {
            return StrategyEvaluation.skipped(
                    "Outside the ERN puts-only entry windows");
        }
        if (alreadyEntered(sleeve, tradingDate)) {
            return StrategyEvaluation.skipped(
                    "This ERN put sleeve already entered today");
        }
        if (sleeve == Sleeve.ZERO_DTE
                && tradingDate.equals(zeroDteBlockedDate)) {
            return StrategyEvaluation.skipped(
                    "The overnight put stop blocks a same-day put today");
        }

        PutSleeveSettings settings = settings(sleeve);
        Optional<LocalDate> expiration = expiration(
                market, tradingDate, sleeve);
        if (expiration.isEmpty()) {
            return StrategyEvaluation.skipped(
                    sleeve == Sleeve.ZERO_DTE
                            ? "No eligible same-day OTM put is available"
                            : "No eligible next-expiration OTM put is available");
        }

        PutSleeveExecutionSettings execution = executionSettings(sleeve);
        Optional<OptionQuote> selected = market.optionChain().stream()
                .filter(quote -> eligibleContract(
                        quote, market, tradingDate, sleeve, settings,
                        execution))
                .filter(quote -> quote.contract().expiration()
                        .equals(expiration.orElseThrow()))
                .min(selectionComparator(market, settings, execution));
        if (selected.isEmpty()) {
            return StrategyEvaluation.skipped(
                    "No put matches the ERN puts-only selection rules");
        }

        OptionQuote shortPut = selected.orElseThrow();
        BigDecimal estimatedMarginPerContract = marginEstimator.estimatePerContract(
                market.underlyingPrice(), shortPut.contract().strike(),
                shortPut.bid(), shortPut.contract().multiplier(),
                marginStressPercent, marginFloorPercent);
        RiskAssessment marginAssessment = riskEngine.assessEstimatedMarginTrade(
                portfolio, market.eventRisk(), estimatedMarginPerContract,
                riskPolicy);
        if (!marginAssessment.allowed()) {
            return StrategyEvaluation.skipped(
                    String.join("; ", marginAssessment.reasons()));
        }

        BigDecimal notionalPerContract = shortPut.contract().strike()
                .multiply(BigDecimal.valueOf(shortPut.contract().multiplier()));
        int leverageQuantity = portfolio.netLiquidation()
                .multiply(BigDecimal.valueOf(settings.targetNotionalLeverage()))
                .divide(notionalPerContract, 0, RoundingMode.FLOOR)
                .intValueExact();
        int quantity = Math.min(
                marginAssessment.maximumQuantity(), leverageQuantity);
        if (quantity < 1) {
            return StrategyEvaluation.skipped(
                    "Target notional leverage is too small for one contract");
        }

        BigDecimal maximumLossPerContract = shortPut.contract().strike()
                .subtract(shortPut.bid())
                .multiply(BigDecimal.valueOf(shortPut.contract().multiplier()))
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalPremium = shortPut.bid()
                .multiply(BigDecimal.valueOf(shortPut.contract().multiplier()))
                .multiply(BigDecimal.valueOf(quantity))
                .setScale(2, RoundingMode.HALF_UP);
        markEntered(sleeve, tradingDate);

        return StrategyEvaluation.proposed(new TradeProposal(
                strategyId(sleeve),
                market.timestamp(),
                List.of(new TradeLeg(
                        OrderAction.SELL, shortPut.contract(), shortPut.bid())),
                quantity,
                shortPut.bid(),
                maximumLossPerContract.multiply(BigDecimal.valueOf(quantity)),
                totalPremium,
                "ERN puts-only " + sleeve.description()
                        + "; target notional leverage="
                        + settings.targetNotionalLeverage()
                        + "x and estimated margin per contract=$"
                        + estimatedMarginPerContract.toPlainString()
        ));
    }

    @Override
    public PositionEvaluation evaluateOpenPosition(
            TradeProposal position,
            MarketSnapshot market
    ) {
        TradeLeg shortLeg = position.legs().stream()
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

        BigDecimal closeDebit = quote.orElseThrow().ask();
        PutSleeveExecutionSettings execution = executionSettings(position);
        BigDecimal stopDebit = position.creditPerSpread()
                .multiply(BigDecimal.valueOf(
                        execution.stopLossPremiumMultiple()));
        OptionContract contract = shortLeg.contract();
        boolean previouslyTriggered = triggeredStopLimits.contains(contract);
        boolean newlyTriggered = closeDebit.compareTo(stopDebit) >= 0;
        if (newlyTriggered) {
            triggeredStopLimits.add(contract);
            if (position.strategyId().equals(OVERNIGHT_STRATEGY_ID)) {
                zeroDteBlockedDate = market.timestamp()
                        .atZone(NEW_YORK).toLocalDate();
            }
        }
        if (triggeredStopLimits.contains(contract)) {
            BigDecimal limitDebit = stopDebit.add(
                    optionTickSize.multiply(
                            BigDecimal.valueOf(
                                    execution.stopLimitOffsetTicks())));
            if (closeDebit.compareTo(limitDebit) > 0) {
                return new PositionEvaluation(
                        PositionAction.HOLD,
                        PositionDecisionReason.NO_EXIT_TRIGGER,
                        Optional.of(closeDebit),
                        Optional.of(pnl(position, contract, closeDebit)),
                        "ERN stop-limit is active but the observed ask "
                                + closeDebit.toPlainString()
                                + " is above its limit "
                                + limitDebit.toPlainString());
            }
            BigDecimal executionDebit = previouslyTriggered
                    ? limitDebit : closeDebit;
            triggeredStopLimits.remove(contract);
            return new PositionEvaluation(
                    PositionAction.CLOSE,
                    PositionDecisionReason.STOP_LOSS,
                    Optional.of(executionDebit),
                    Optional.of(pnl(position, contract, executionDebit)),
                    "ERN puts-only stop-limit filled at or below "
                            + limitDebit.toPlainString()
                            + (previouslyTriggered
                            ? "; conservative fill assumed at the limit after an observed gap"
                            : ""));
        }
        return new PositionEvaluation(
                PositionAction.HOLD,
                PositionDecisionReason.NO_EXIT_TRIGGER,
                Optional.of(closeDebit),
                Optional.of(pnl(position, contract, closeDebit)),
                "Hold to settlement unless the ERN puts-only stop is observed");
    }

    private BigDecimal pnl(
            TradeProposal position,
            OptionContract contract,
            BigDecimal closeDebit
    ) {
        return position.creditPerSpread()
                .subtract(closeDebit)
                .multiply(BigDecimal.valueOf(contract.multiplier()))
                .multiply(BigDecimal.valueOf(position.quantity()))
                .setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public boolean canOpenAdditionalPosition(
            List<TradeProposal> openPositions,
            MarketSnapshot market
    ) {
        if (!mode.includesZeroDte()) {
            return false;
        }
        LocalTime marketTime = market.timestamp().atZone(NEW_YORK).toLocalTime();
        if (!inWindow(marketTime, ZERO_DTE_ENTRY_START, ZERO_DTE_ENTRY_END)
                || openPositions.size() != 1) {
            return false;
        }
        TradeProposal overnightPosition = openPositions.get(0);
        if (!overnightPosition.strategyId().equals(OVERNIGHT_STRATEGY_ID)) {
            return false;
        }
        TradeLeg shortLeg = overnightPosition.legs().stream()
                .filter(leg -> leg.action() == OrderAction.SELL)
                .findFirst()
                .orElseThrow();
        Optional<OptionQuote> currentQuote = market.optionChain().stream()
                .filter(quote -> quote.contract().equals(shortLeg.contract()))
                .findFirst();
        if (currentQuote.isEmpty()) {
            return false;
        }
        OptionQuote quote = currentQuote.orElseThrow();
        boolean remainsOtm = quote.contract().strike()
                .compareTo(market.underlyingPrice()) < 0;
        boolean deltaIsSafe = quote.delta().abs().doubleValue()
                <= OVERNIGHT_DANGER_DELTA;
        boolean premiumIsSafe = quote.ask().compareTo(
                overnightPosition.creditPerSpread()
                        .multiply(OVERNIGHT_DANGER_PREMIUM_MULTIPLE)) < 0;
        return remainsOtm && deltaIsSafe && premiumIsSafe;
    }

    private Sleeve sleeveAt(LocalTime marketTime) {
        if (mode.includesZeroDte()
                && inWindow(marketTime,
                        ZERO_DTE_ENTRY_START, ZERO_DTE_ENTRY_END)) {
            return Sleeve.ZERO_DTE;
        }
        if (mode.includesOneDte() && inWindow(
                marketTime, OVERNIGHT_ENTRY_START, OVERNIGHT_ENTRY_END)) {
            return Sleeve.OVERNIGHT;
        }
        return null;
    }

    private Optional<LocalDate> expiration(
            MarketSnapshot market,
            LocalDate tradingDate,
            Sleeve sleeve
    ) {
        if (sleeve == Sleeve.ZERO_DTE) {
            return market.optionChain().stream()
                    .filter(quote -> baseEligibleContract(
                            quote, market, tradingDate, sleeve))
                    .map(quote -> quote.contract().expiration())
                    .filter(tradingDate::equals)
                    .findFirst();
        }
        return market.optionChain().stream()
                .filter(quote -> baseEligibleContract(
                        quote, market, tradingDate, sleeve))
                .map(quote -> quote.contract().expiration())
                .min(LocalDate::compareTo);
    }

    private boolean eligibleContract(
            OptionQuote quote,
            MarketSnapshot market,
            LocalDate tradingDate,
            Sleeve sleeve,
            PutSleeveSettings settings,
            PutSleeveExecutionSettings execution
    ) {
        return baseEligibleContract(quote, market, tradingDate, sleeve)
                && quote.delta().abs().doubleValue()
                        <= settings.maximumDelta()
                && (!execution.safetyEnabled()
                        || quote.bid().compareTo(
                                execution.minimumCredit()) >= 0)
                && (!execution.safetyEnabled()
                        || ivToVixRatio(quote, market).compareTo(
                                BigDecimal.valueOf(
                                        execution.minimumIvToVixRatio())) >= 0);
    }

    private boolean baseEligibleContract(
            OptionQuote quote,
            MarketSnapshot market,
            LocalDate tradingDate,
            Sleeve sleeve
    ) {
        boolean eligibleExpiration = sleeve == Sleeve.ZERO_DTE
                ? quote.contract().expiration().equals(tradingDate)
                : quote.contract().expiration().isAfter(tradingDate);
        return quote.contract().symbol().equalsIgnoreCase(underlying)
                && quote.contract().type() == OptionType.PUT
                && eligibleExpiration
                && quote.contract().strike().compareTo(
                        market.underlyingPrice()) < 0
                && quote.bid().signum() > 0
                && quote.ask().compareTo(quote.bid()) >= 0
                && quote.delta().abs().signum() > 0;
    }

    private BigDecimal selectionScore(
            OptionQuote quote,
            MarketSnapshot market,
            PutSleeveSettings settings
    ) {
        return normalizedDistance(quote.bid(), settings.targetPremium())
                .add(normalizedDistance(
                        quote.delta().abs(),
                        BigDecimal.valueOf(settings.targetDelta())))
                .add(normalizedDistance(
                        ivToVixRatio(quote, market),
                        BigDecimal.valueOf(settings.targetIvToVixRatio())));
    }

    private Comparator<OptionQuote> selectionComparator(
            MarketSnapshot market,
            PutSleeveSettings settings,
            PutSleeveExecutionSettings execution
    ) {
        if (execution.safetyEnabled()) {
            return Comparator
                    .comparing((OptionQuote quote) ->
                            selectionScore(quote, market, settings))
                    .thenComparing(OptionQuote::bid,
                            Comparator.reverseOrder());
        }
        return Comparator
                .comparing((OptionQuote quote) ->
                        premiumDistance(quote, settings))
                .thenComparing(quote -> deltaDistance(quote, settings))
                .thenComparing(quote ->
                        ivToVixDistance(quote, market, settings))
                .thenComparing(OptionQuote::bid,
                        Comparator.reverseOrder());
    }

    private BigDecimal normalizedDistance(
            BigDecimal value,
            BigDecimal target
    ) {
        return value.subtract(target).abs()
                .divide(target, 8, RoundingMode.HALF_UP);
    }

    private BigDecimal premiumDistance(
            OptionQuote quote,
            PutSleeveSettings settings
    ) {
        return quote.bid().subtract(settings.targetPremium()).abs();
    }

    private BigDecimal deltaDistance(
            OptionQuote quote,
            PutSleeveSettings settings
    ) {
        return quote.delta().abs()
                .subtract(BigDecimal.valueOf(settings.targetDelta())).abs();
    }

    private BigDecimal ivToVixDistance(
            OptionQuote quote,
            MarketSnapshot market,
            PutSleeveSettings settings
    ) {
        return ivToVixRatio(quote, market).subtract(
                BigDecimal.valueOf(settings.targetIvToVixRatio())).abs();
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

    private boolean alreadyEntered(Sleeve sleeve, LocalDate tradingDate) {
        return tradingDate.equals(sleeve == Sleeve.ZERO_DTE
                ? lastZeroDteEntryDate : lastOvernightEntryDate);
    }

    private void markEntered(Sleeve sleeve, LocalDate tradingDate) {
        if (sleeve == Sleeve.ZERO_DTE) {
            lastZeroDteEntryDate = tradingDate;
        } else {
            lastOvernightEntryDate = tradingDate;
        }
    }

    private PutSleeveSettings settings(Sleeve sleeve) {
        return sleeve == Sleeve.ZERO_DTE ? zeroDte : overnight;
    }

    private PutSleeveExecutionSettings executionSettings(Sleeve sleeve) {
        return sleeve == Sleeve.ZERO_DTE
                ? zeroDteExecution : overnightExecution;
    }

    private PutSleeveExecutionSettings executionSettings(
            TradeProposal position
    ) {
        if (position.strategyId().equals(ZERO_DTE_STRATEGY_ID)) {
            return zeroDteExecution;
        }
        if (position.strategyId().equals(OVERNIGHT_STRATEGY_ID)) {
            return overnightExecution;
        }
        throw new IllegalArgumentException(
                "Unsupported ERN position strategy: "
                        + position.strategyId());
    }

    private String strategyId(Sleeve sleeve) {
        return sleeve == Sleeve.ZERO_DTE
                ? ZERO_DTE_STRATEGY_ID : OVERNIGHT_STRATEGY_ID;
    }

    private boolean inWindow(
            LocalTime value,
            LocalTime start,
            LocalTime end
    ) {
        return !value.isBefore(start) && !value.isAfter(end);
    }

    private static boolean positive(double value) {
        return Double.isFinite(value) && value > 0;
    }

    public record PutSleeveSettings(
            BigDecimal targetPremium,
            double targetDelta,
            double maximumDelta,
            double targetIvToVixRatio,
            double targetNotionalLeverage
    ) {
        public PutSleeveSettings {
            if (targetPremium == null || targetPremium.signum() <= 0) {
                throw new IllegalArgumentException(
                        "targetPremium must be positive");
            }
            if (!positive(targetDelta) || targetDelta > maximumDelta
                    || maximumDelta > 1) {
                throw new IllegalArgumentException(
                        "target and maximum delta are invalid");
            }
            if (!positive(targetIvToVixRatio)
                    || !positive(targetNotionalLeverage)) {
                throw new IllegalArgumentException(
                        "IV/VIX ratio and leverage must be positive");
            }
        }
    }

    public record PutSleeveExecutionSettings(
            BigDecimal minimumCredit,
            double minimumIvToVixRatio,
            double stopLossPremiumMultiple,
            int stopLimitOffsetTicks,
            boolean safetyEnabled
    ) {
        public PutSleeveExecutionSettings {
            if (minimumCredit == null || minimumCredit.signum() < 0) {
                throw new IllegalArgumentException(
                        "minimumCredit cannot be negative");
            }
            if (!Double.isFinite(minimumIvToVixRatio)
                    || minimumIvToVixRatio < 0) {
                throw new IllegalArgumentException(
                        "minimumIvToVixRatio cannot be negative");
            }
            if (!positive(stopLossPremiumMultiple)) {
                throw new IllegalArgumentException(
                        "stopLossPremiumMultiple must be positive");
            }
            if (stopLimitOffsetTicks < 1) {
                throw new IllegalArgumentException(
                        "stopLimitOffsetTicks must be positive");
            }
        }
    }

    private enum Sleeve {
        ZERO_DTE("same-day put"),
        OVERNIGHT("overnight next-expiration put");

        private final String description;

        Sleeve(String description) {
            this.description = description;
        }

        private String description() {
            return description;
        }
    }
}
