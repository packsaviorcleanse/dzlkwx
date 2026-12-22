// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.strategy;

import com.optionsbacktester.backtest.BacktestEngine;
import com.optionsbacktester.backtest.BacktestSettings;
import com.optionsbacktester.backtest.BacktestTrade;
import com.optionsbacktester.domain.EventRiskLevel;
import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.OptionContract;
import com.optionsbacktester.domain.OptionQuote;
import com.optionsbacktester.domain.OptionType;
import com.optionsbacktester.domain.PortfolioSnapshot;
import com.optionsbacktester.domain.PositionAction;
import com.optionsbacktester.domain.PositionDecisionReason;
import com.optionsbacktester.risk.RiskEngine;
import com.optionsbacktester.risk.RiskPolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EarlyRetirementNowPutsOnlyStrategyTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 7, 20);
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);

    @Test
    void opensSameDayPutNearTheOpen() {
        var strategy = strategy();
        Instant open = Instant.parse("2026-07-20T13:30:00Z");
        OptionQuote zeroDte = quote(
                open, MONDAY, "580", "-0.0039", "0.01", "0.02");

        var proposal = strategy.evaluate(
                market(open, List.of(zeroDte)), portfolio(open))
                .proposal().orElseThrow();

        assertThat(proposal.strategyId()).isEqualTo(
                EarlyRetirementNowPutsOnlyStrategy.ZERO_DTE_STRATEGY_ID);
        assertThat(proposal.legs().get(0).contract().expiration())
                .isEqualTo(MONDAY);
        assertThat(proposal.quantity()).isEqualTo(3);
    }

    @Test
    void opensNearestFuturePutNearTheClose() {
        var strategy = strategy();
        Instant close = Instant.parse("2026-07-20T19:30:00Z");
        OptionQuote sameDay = quote(
                close, MONDAY, "580", "-0.0032", "0.01", "0.02");
        OptionQuote nextExpiration = quote(
                close, TUESDAY, "580", "-0.0032", "0.015", "0.02");

        var proposal = strategy.evaluate(
                market(close, List.of(sameDay, nextExpiration)),
                portfolio(close)).proposal().orElseThrow();

        assertThat(proposal.strategyId()).isEqualTo(
                EarlyRetirementNowPutsOnlyStrategy.OVERNIGHT_STRATEGY_ID);
        assertThat(proposal.legs().get(0).contract().expiration())
                .isEqualTo(TUESDAY);
        assertThat(proposal.quantity()).isEqualTo(6);
    }

    @Test
    void oneDteOnlyModeDoesNotOpenSameDayPuts() {
        var strategy = strategy(ErnPutMode.ONE_DTE_ONLY,
                execution("0", 0, 15, 3),
                execution("0", 0, 15, 3));
        Instant open = Instant.parse("2026-07-20T13:30:00Z");

        assertThat(strategy.evaluate(
                market(open, List.of(quote(
                        open, MONDAY, "580", "-0.0039", "0.01", "0.02"))),
                portfolio(open)).proposal()).isEmpty();

        Instant close = Instant.parse("2026-07-20T19:30:00Z");
        assertThat(strategy.evaluate(
                market(close, List.of(quote(
                        close, TUESDAY, "580", "-0.0032", "0.015", "0.02"))),
                portfolio(close)).proposal()).isPresent();
    }

    @Test
    void zeroDteOnlyModeDoesNotOpenOvernightPuts() {
        var strategy = strategy(ErnPutMode.ZERO_DTE_ONLY,
                execution("0", 0, 15, 3),
                execution("0", 0, 15, 3));
        Instant close = Instant.parse("2026-07-20T19:30:00Z");

        assertThat(strategy.evaluate(
                market(close, List.of(quote(
                        close, TUESDAY, "580", "-0.0032", "0.015", "0.02"))),
                portfolio(close)).proposal()).isEmpty();
    }

    @Test
    void waitsForAZeroDteQuoteMeetingTheHardFilters() {
        var strategy = strategy(ErnPutMode.ZERO_DTE_ONLY,
                execution("0", 0, 15, 3),
                execution("0.015", 1.5, 15, 3, true));
        Instant open = Instant.parse("2026-07-20T13:30:00Z");
        OptionQuote cheap = quote(
                open, MONDAY, "580", "-0.0039", "0.01", "0.02");

        assertThat(strategy.evaluate(
                market(open, List.of(cheap)), portfolio(open)).proposal())
                .isEmpty();

        Instant later = Instant.parse("2026-07-20T13:35:00Z");
        OptionQuote eligible = quote(
                later, MONDAY, "580", "-0.0039", "0.015", "0.02");
        assertThat(strategy.evaluate(
                market(later, List.of(eligible)), portfolio(later)).proposal())
                .isPresent();
    }

    @Test
    void ranksCandidatesByCombinedNormalizedTargetDistance() {
        var strategy = strategy(ErnPutMode.ZERO_DTE_ONLY,
                execution("0", 0, 15, 3),
                execution("0", 0, 15, 3, true));
        Instant open = Instant.parse("2026-07-20T13:30:00Z");
        OptionQuote exactPremiumButPoorDelta = quote(
                open, MONDAY, "590", "-0.015", "0.01", "0.02");
        OptionQuote betterOverallMatch = quote(
                open, MONDAY, "580", "-0.0039", "0.02", "0.03");

        var proposal = strategy.evaluate(
                market(open, List.of(
                        exactPremiumButPoorDelta, betterOverallMatch)),
                portfolio(open)).proposal().orElseThrow();

        assertThat(proposal.legs().get(0).contract().strike())
                .isEqualByComparingTo("580");
    }

    @Test
    void disabledSafetyRestoresPremiumFirstCandidateRanking() {
        var strategy = strategy(ErnPutMode.ZERO_DTE_ONLY,
                execution("0", 0, 15, 3),
                execution("0.015", 1.5, 15, 3, false));
        Instant open = Instant.parse("2026-07-20T13:30:00Z");
        OptionQuote exactPremiumButPoorDelta = quote(
                open, MONDAY, "590", "-0.015", "0.01", "0.02");
        OptionQuote betterOverallMatch = quote(
                open, MONDAY, "580", "-0.0039", "0.02", "0.03");

        var proposal = strategy.evaluate(
                market(open, List.of(
                        exactPremiumButPoorDelta, betterOverallMatch)),
                portfolio(open)).proposal().orElseThrow();

        assertThat(proposal.legs().get(0).contract().strike())
                .isEqualByComparingTo("590");
    }

    @Test
    void appliesIndependentStopMultiplesToEachSleeve() {
        var strategy = strategy(ErnPutMode.BOTH,
                execution("0", 0, 15, 3),
                execution("0", 0, 10, 3));
        Instant open = Instant.parse("2026-07-20T13:30:00Z");
        var zeroDte = strategy.evaluate(
                market(open, List.of(quote(
                        open, MONDAY, "580", "-0.0039", "0.01", "0.02"))),
                portfolio(open)).proposal().orElseThrow();
        Instant later = Instant.parse("2026-07-20T14:00:00Z");

        assertThat(strategy.evaluateOpenPosition(
                zeroDte, market(later, List.of(quote(
                        later, MONDAY, "580", "-0.10", "0.09", "0.10"))))
                .action()).isEqualTo(PositionAction.CLOSE);

        Instant close = Instant.parse("2026-07-20T19:30:00Z");
        var overnight = strategy.evaluate(
                market(close, List.of(quote(
                        close, TUESDAY, "580", "-0.0032", "0.015", "0.02"))),
                portfolio(close)).proposal().orElseThrow();
        Instant overnightLater = Instant.parse("2026-07-20T19:35:00Z");
        assertThat(strategy.evaluateOpenPosition(
                overnight, market(overnightLater, List.of(quote(
                        overnightLater, TUESDAY, "580", "-0.10",
                        "0.14", "0.15")))).action())
                .isEqualTo(PositionAction.HOLD);
    }

    @Test
    void doesNotSubstituteLaterExpirationWhenNearestHasNoEligibleDelta() {
        var strategy = strategy();
        Instant close = Instant.parse("2026-07-20T19:30:00Z");
        OptionQuote nearestButTooRisky = quote(
                close, TUESDAY, "590", "-0.02", "0.015", "0.02");
        OptionQuote laterEligible = quote(
                close, TUESDAY.plusDays(1), "580", "-0.0032",
                "0.015", "0.02");

        assertThat(strategy.evaluate(
                market(close, List.of(nearestButTooRisky, laterEligible)),
                portfolio(close)).proposal()).isEmpty();
    }

    @Test
    void skipsAdditionalSameDayPutWhenOvernightPutIsThreatened() {
        var strategy = strategy();
        Instant close = Instant.parse("2026-07-20T19:30:00Z");
        var overnight = strategy.evaluate(
                market(close, List.of(quote(
                        close, TUESDAY, "580", "-0.0032", "0.015", "0.02"))),
                portfolio(close)).proposal().orElseThrow();
        Instant nextOpen = Instant.parse("2026-07-21T13:30:00Z");
        OptionQuote threatened = quote(
                nextOpen, TUESDAY, "580", "-0.15", "2.00", "2.20");

        assertThat(strategy.canOpenAdditionalPosition(
                List.of(overnight), market(nextOpen, List.of(threatened))))
                .isFalse();
    }

    @Test
    void closesEitherSleeveAtConfiguredPremiumMultipleStop() {
        var strategy = strategy();
        Instant open = Instant.parse("2026-07-20T13:30:00Z");
        var position = strategy.evaluate(
                market(open, List.of(quote(
                        open, MONDAY, "580", "-0.0039", "0.01", "0.02"))),
                portfolio(open)).proposal().orElseThrow();
        Instant later = Instant.parse("2026-07-20T14:00:00Z");
        OptionQuote stopped = quote(
                later, MONDAY, "580", "-0.20", "0.14", "0.16");

        var evaluation = strategy.evaluateOpenPosition(
                position, market(later, List.of(stopped)));

        assertThat(evaluation.action()).isEqualTo(PositionAction.CLOSE);
        assertThat(evaluation.reason()).isEqualTo(
                PositionDecisionReason.STOP_LOSS);
        assertThat(evaluation.executableCloseDebit().orElseThrow())
                .isEqualByComparingTo("0.16");
    }

    @Test
    void doesNotFillStopLimitAtAnAskAboveItsLimit() {
        var strategy = strategy();
        Instant open = Instant.parse("2026-07-20T13:30:00Z");
        var position = strategy.evaluate(
                market(open, List.of(quote(
                        open, MONDAY, "580", "-0.0039", "0.01", "0.02"))),
                portfolio(open)).proposal().orElseThrow();
        Instant later = Instant.parse("2026-07-20T14:00:00Z");
        OptionQuote jumpedAsk = quote(
                later, MONDAY, "580", "-0.20", "11.00", "12.00");

        var evaluation = strategy.evaluateOpenPosition(
                position, market(later, List.of(jumpedAsk)));

        assertThat(evaluation.action()).isEqualTo(PositionAction.HOLD);
        assertThat(evaluation.explanation()).contains("above its limit 0.18");
    }

    @Test
    void conservativelyFillsAtLimitWhenAskReturnsBelowLimit() {
        var strategy = strategy();
        Instant open = Instant.parse("2026-07-20T13:30:00Z");
        var position = strategy.evaluate(
                market(open, List.of(quote(
                        open, MONDAY, "580", "-0.0039", "0.01", "0.02"))),
                portfolio(open)).proposal().orElseThrow();
        Instant triggerTime = Instant.parse("2026-07-20T14:00:00Z");
        strategy.evaluateOpenPosition(position, market(triggerTime, List.of(
                quote(triggerTime, MONDAY, "580", "-0.20", "11.00", "12.00"))));
        Instant fillTime = Instant.parse("2026-07-20T14:05:00Z");

        var evaluation = strategy.evaluateOpenPosition(
                position, market(fillTime, List.of(quote(
                        fillTime, MONDAY, "580", "-0.10", "0.16", "0.17"))));

        assertThat(evaluation.action()).isEqualTo(PositionAction.CLOSE);
        assertThat(evaluation.reason()).isEqualTo(
                PositionDecisionReason.STOP_LOSS);
        assertThat(evaluation.executableCloseDebit().orElseThrow())
                .isEqualByComparingTo("0.18");
        assertThat(evaluation.explanation())
                .contains("conservative fill assumed at the limit");
    }

    @Test
    void usesFiveCentTicksForSpxwStopLimit() {
        var strategy = strategy("SPXW");
        Instant open = Instant.parse("2026-07-20T13:30:00Z");
        OptionContract contract = contract(
                "SPXW", MONDAY, "5800");
        var position = strategy.evaluate(
                market("SPXW", "6000", open, List.of(quote(
                        contract, open, "-0.0039", "0.10", "0.15"))),
                portfolio(open, "1000000")).proposal().orElseThrow();
        Instant later = Instant.parse("2026-07-20T14:00:00Z");

        var evaluation = strategy.evaluateOpenPosition(
                position, market("SPXW", "6000", later, List.of(quote(
                        contract, later, "-0.20", "11.00", "12.00"))));

        assertThat(evaluation.action()).isEqualTo(PositionAction.HOLD);
        assertThat(evaluation.explanation()).contains("above its limit 1.65");
    }

    @Test
    void overnightStopBlocksSameDayPutForThatSession() {
        var strategy = strategy();
        Instant close = Instant.parse("2026-07-20T19:30:00Z");
        var overnight = strategy.evaluate(
                market(close, List.of(quote(
                        close, TUESDAY, "580", "-0.0032", "0.015", "0.02"))),
                portfolio(close)).proposal().orElseThrow();
        Instant nextOpen = Instant.parse("2026-07-21T13:30:00Z");
        OptionQuote stopped = quote(
                nextOpen, TUESDAY, "580", "-0.20", "0.22", "0.24");
        strategy.evaluateOpenPosition(
                overnight, market(nextOpen, List.of(stopped)));

        OptionQuote zeroDte = quote(
                nextOpen, TUESDAY, "570", "-0.0039", "0.01", "0.02");
        assertThat(strategy.evaluate(
                market(nextOpen, List.of(zeroDte)), portfolio(nextOpen))
                .proposal()).isEmpty();
    }

    @Test
    void backtestCombinesOvernightAndSafeSameDayPut() {
        var strategy = strategy();
        var engine = new BacktestEngine(strategy);
        Instant mondayClose = Instant.parse("2026-07-20T19:30:00Z");
        Instant tuesdayOpen = Instant.parse("2026-07-21T13:30:00Z");
        Instant tuesdayClose = Instant.parse("2026-07-21T20:00:00Z");
        OptionContract overnightContract = contract(TUESDAY, "580");

        var report = engine.run(List.of(
                market(mondayClose, List.of(quote(
                        overnightContract, mondayClose, "-0.0032",
                        "0.015", "0.02"))),
                market(tuesdayOpen, List.of(
                        quote(overnightContract, tuesdayOpen, "-0.001",
                                "0.005", "0.02"),
                        quote(tuesdayOpen, TUESDAY, "575", "-0.0039",
                                "0.01", "0.02"))),
                market(tuesdayClose, List.of())
        ), new BacktestSettings(
                new BigDecimal("100000"), BigDecimal.ZERO, 100));

        assertThat(report.trades()).isEqualTo(2);
        assertThat(report.tradeLog()).extracting(BacktestTrade::strategyId)
                .containsExactlyInAnyOrder(
                        EarlyRetirementNowPutsOnlyStrategy.OVERNIGHT_STRATEGY_ID,
                        EarlyRetirementNowPutsOnlyStrategy.ZERO_DTE_STRATEGY_ID);
    }

    private EarlyRetirementNowPutsOnlyStrategy strategy() {
        return strategy("XSP");
    }

    private EarlyRetirementNowPutsOnlyStrategy strategy(String underlying) {
        boolean xsp = underlying.equals("XSP");
        var overnight = new EarlyRetirementNowPutsOnlyStrategy.PutSleeveSettings(
                new BigDecimal(xsp ? "0.015" : "0.15"),
                0.0032, 0.01, 2.0, 3.5);
        var zeroDte = new EarlyRetirementNowPutsOnlyStrategy.PutSleeveSettings(
                new BigDecimal(xsp ? "0.01" : "0.10"),
                0.0039, 0.015, 1.5, 1.75);
        return new EarlyRetirementNowPutsOnlyStrategy(
                underlying, overnight, zeroDte, 15, 3,
                new BigDecimal(xsp ? "0.01" : "0.05"), 20, 10,
                new RiskPolicy(100, 100, 100, 0, 100, 20),
                new RiskEngine());
    }

    private EarlyRetirementNowPutsOnlyStrategy strategy(
            ErnPutMode mode,
            EarlyRetirementNowPutsOnlyStrategy.PutSleeveExecutionSettings
                    overnightExecution,
            EarlyRetirementNowPutsOnlyStrategy.PutSleeveExecutionSettings
                    zeroDteExecution
    ) {
        var overnight = new EarlyRetirementNowPutsOnlyStrategy.PutSleeveSettings(
                new BigDecimal("0.015"), 0.0032, 0.01, 2.0, 3.5);
        var zeroDte = new EarlyRetirementNowPutsOnlyStrategy.PutSleeveSettings(
                new BigDecimal("0.01"), 0.0039, 0.015, 1.5, 1.75);
        return new EarlyRetirementNowPutsOnlyStrategy(
                "XSP", mode, overnight, zeroDte,
                overnightExecution, zeroDteExecution,
                new BigDecimal("0.01"), 20, 10,
                new RiskPolicy(100, 100, 100, 0, 100, 20),
                new RiskEngine());
    }

    private EarlyRetirementNowPutsOnlyStrategy.PutSleeveExecutionSettings
    execution(
            String minimumCredit,
            double minimumIvToVix,
            double stopMultiple,
            int stopTicks
    ) {
        return execution(minimumCredit, minimumIvToVix,
                stopMultiple, stopTicks, false);
    }

    private EarlyRetirementNowPutsOnlyStrategy.PutSleeveExecutionSettings
    execution(
            String minimumCredit,
            double minimumIvToVix,
            double stopMultiple,
            int stopTicks,
            boolean safetyEnabled
    ) {
        return new EarlyRetirementNowPutsOnlyStrategy.PutSleeveExecutionSettings(
                new BigDecimal(minimumCredit), minimumIvToVix,
                stopMultiple, stopTicks, safetyEnabled);
    }

    private MarketSnapshot market(
            Instant timestamp,
            List<OptionQuote> quotes
    ) {
        return market("XSP", "600", timestamp, quotes);
    }

    private MarketSnapshot market(
            String underlying,
            String underlyingPrice,
            Instant timestamp,
            List<OptionQuote> quotes
    ) {
        return new MarketSnapshot(
                timestamp, underlying, new BigDecimal(underlyingPrice),
                new BigDecimal("20"), EventRiskLevel.NORMAL, quotes);
    }

    private PortfolioSnapshot portfolio(Instant timestamp) {
        return portfolio(timestamp, "100000");
    }

    private PortfolioSnapshot portfolio(
            Instant timestamp,
            String netLiquidation
    ) {
        return new PortfolioSnapshot(
                timestamp, new BigDecimal(netLiquidation),
                new BigDecimal(netLiquidation), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private OptionQuote quote(
            Instant timestamp,
            LocalDate expiration,
            String strike,
            String delta,
            String bid,
            String ask
    ) {
        return quote(contract(expiration, strike), timestamp, delta, bid, ask);
    }

    private OptionQuote quote(
            OptionContract contract,
            Instant timestamp,
            String delta,
            String bid,
            String ask
    ) {
        return new OptionQuote(
                contract, timestamp, new BigDecimal(bid), new BigDecimal(ask),
                new BigDecimal(delta), new BigDecimal("0.30"),
                new BigDecimal("600"));
    }

    private OptionContract contract(LocalDate expiration, String strike) {
        return contract("XSP", expiration, strike);
    }

    private OptionContract contract(
            String underlying,
            LocalDate expiration,
            String strike
    ) {
        return new OptionContract(
                underlying, underlying, expiration, new BigDecimal(strike),
                OptionType.PUT, 100);
    }
}
