// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.strategy;

import com.optionsbacktester.domain.EventRiskLevel;
import com.optionsbacktester.domain.ExpirationCutoff;
import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.OptionContract;
import com.optionsbacktester.domain.OptionQuote;
import com.optionsbacktester.domain.OptionType;
import com.optionsbacktester.domain.PortfolioSnapshot;
import com.optionsbacktester.domain.PositionAction;
import com.optionsbacktester.domain.PositionDecisionReason;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WealthyOptionReplicationStrategyTest {

    private static final Instant NOW = Instant.parse("2026-07-24T15:00:00Z");

    private final WealthyOptionReplicationStrategy strategy =
            new WealthyOptionReplicationStrategy(
                    "WO_PUT_065", "SPX", OptionType.PUT,
                    0.065, 72, 30, 20, 1, 4, null);

    @Test
    void choosesNearestExpirationBeforeClosestDelta() {
        OptionQuote nearestExpiration = quote(
                LocalDate.of(2026, 7, 25), "4900", "-0.050", "1.00", "1.10");
        OptionQuote fartherPerfectDelta = quote(
                LocalDate.of(2026, 7, 27), "4850", "-0.065", "1.20", "1.30");

        var result = strategy.evaluate(
                market(List.of(fartherPerfectDelta, nearestExpiration)),
                portfolio("1000000"));

        assertThat(result.proposal()).isPresent();
        assertThat(result.proposal().orElseThrow().legs().get(0).contract()
                .expiration()).isEqualTo(LocalDate.of(2026, 7, 25));
    }

    @Test
    void sizesFromSleeveAllocationAndTwentyPercentOfShortStrike() {
        var result = strategy.evaluate(
                market(List.of(quote(
                        LocalDate.of(2026, 7, 25), "4900", "-0.065", "1.00", "1.10"))),
                portfolio("1000000"));

        var proposal = result.proposal().orElseThrow();
        assertThat(proposal.quantity()).isEqualTo(3);
        assertThat(proposal.creditPerSpread()).isEqualByComparingTo("1.0400");
        assertThat(proposal.maximumLossUsd()).isEqualByComparingTo("294000.00");
        assertThat(proposal.targetProfitUsd()).isEqualByComparingTo("224.64");
    }

    @Test
    void roundsQuantityToNearestContractInsteadOfAlwaysRoundingDown() {
        var result = strategy.evaluate(
                market(List.of(quote(
                        LocalDate.of(2026, 7, 25), "4900", "-0.065", "1.00", "1.10"))),
                portfolio("850000"));

        var proposal = result.proposal().orElseThrow();
        assertThat(proposal.quantity()).isEqualTo(3);
        assertThat(proposal.maximumLossUsd()).isEqualByComparingTo("294000.00");
    }

    @Test
    void fillsPersistentGtcAtLimitAndOtherwiseHoldsLossToExpiration() {
        OptionQuote entry = quote(
                LocalDate.of(2026, 7, 25), "4900", "-0.065", "1.00", "1.10");
        var position = strategy.evaluate(
                market(List.of(entry)), portfolio("1000000"))
                .proposal().orElseThrow();

        OptionQuote targetQuote = quoteAt(
                LocalDate.of(2026, 7, 25), "4900", "-0.010",
                "0.20", "0.32", Instant.parse("2026-07-24T16:00:00Z"));
        var target = strategy.evaluateOpenPosition(
                position, marketAt(targetQuote.timestamp(), List.of(targetQuote)));
        assertThat(target.action()).isEqualTo(PositionAction.CLOSE);
        assertThat(target.reason()).isEqualTo(PositionDecisionReason.PROFIT_TARGET);
        assertThat(target.executableCloseDebit().orElseThrow())
                .isEqualByComparingTo("0.2912");
        assertThat(targetQuote.ask()).isGreaterThan(
                target.executableCloseDebit().orElseThrow());
        assertThat(strategy.inferredProfitTargetFills()).isEqualTo(1);

        OptionQuote losingQuote = quoteAt(
                LocalDate.of(2026, 7, 25), "4900", "-0.30",
                "9.80", "10.00", Instant.parse("2026-07-24T17:00:00Z"));
        var losing = strategy.evaluateOpenPosition(
                position, marketAt(losingQuote.timestamp(), List.of(losingQuote)));
        assertThat(losing.action()).isEqualTo(PositionAction.HOLD);
        assertThat(losing.reason()).isEqualTo(PositionDecisionReason.NO_EXIT_TRIGGER);
    }

    @Test
    void rejectsWideEntryQuoteAndRetriesOnTheNextFrame() {
        OptionQuote corrupted = quoteAt(
                LocalDate.of(2026, 7, 25), "4900", "-0.065",
                "0.05", "18.70", NOW);

        assertThat(strategy.evaluate(
                market(List.of(corrupted)), portfolio("1000000"))
                .proposal()).isEmpty();
        assertThat(strategy.spreadRejectedEntryFrames()).isEqualTo(1);

        Instant nextFrame = Instant.parse("2026-07-24T15:05:00Z");
        OptionQuote valid = quoteAt(
                LocalDate.of(2026, 7, 25), "4900", "-0.065",
                "1.00", "1.10", nextFrame);

        assertThat(strategy.evaluate(
                marketAt(nextFrame, List.of(valid)), portfolio("1000000"))
                .proposal()).isPresent();
    }

    @Test
    void rejectsEntryWhenNearestDeltaIsTooFarFromTarget() {
        OptionQuote wrongDelta = quote(
                LocalDate.of(2026, 7, 25), "4900", "-0.4759",
                "83.00", "93.00");

        assertThat(strategy.evaluate(
                market(List.of(wrongDelta)), portfolio("1000000"))
                .proposal()).isEmpty();
        assertThat(strategy.deltaRejectedEntryFrames()).isEqualTo(1);
    }

    @Test
    void doesNotExecuteProfitTargetFromAWideQuote() {
        OptionQuote entry = quote(
                LocalDate.of(2026, 7, 25), "4900", "-0.065",
                "1.00", "1.10");
        var position = strategy.evaluate(
                market(List.of(entry)), portfolio("1000000"))
                .proposal().orElseThrow();
        OptionQuote wideTargetObservation = quoteAt(
                LocalDate.of(2026, 7, 25), "4900", "-0.010",
                "0.01", "0.30", Instant.parse("2026-07-24T16:00:00Z"));

        var evaluation = strategy.evaluateOpenPosition(
                position,
                marketAt(wideTargetObservation.timestamp(),
                        List.of(wideTargetObservation)));

        assertThat(evaluation.action()).isEqualTo(PositionAction.HOLD);
        assertThat(evaluation.executableCloseDebit().orElseThrow())
                .isEqualByComparingTo("0.30");
        assertThat(strategy.spreadRejectedProfitTargetFrames()).isEqualTo(1);
    }

    @Test
    void executesProfitTargetWhenAskIsDirectlyMarketableDespiteWideSpread() {
        OptionQuote entry = quote(
                LocalDate.of(2026, 7, 25), "4900", "-0.065",
                "1.00", "1.10");
        var position = strategy.evaluate(
                market(List.of(entry)), portfolio("1000000"))
                .proposal().orElseThrow();
        OptionQuote directlyMarketable = quoteAt(
                LocalDate.of(2026, 7, 25), "4900", "-0.010",
                "0.00", "0.20", Instant.parse("2026-07-24T16:00:00Z"));

        var evaluation = strategy.evaluateOpenPosition(
                position,
                marketAt(directlyMarketable.timestamp(),
                        List.of(directlyMarketable)));

        assertThat(evaluation.action()).isEqualTo(PositionAction.CLOSE);
        assertThat(evaluation.executableCloseDebit().orElseThrow())
                .isEqualByComparingTo("0.2912");
        assertThat(strategy.spreadRejectedProfitTargetFrames()).isZero();
        assertThat(strategy.directAskProfitTargetFills()).isEqualTo(1);
    }

    @Test
    void zeroBidAndAskCannotProveAProfitTargetFill() {
        OptionQuote entry = quote(
                LocalDate.of(2026, 7, 25), "4900", "-0.065",
                "1.00", "1.10");
        var position = strategy.evaluate(
                market(List.of(entry)), portfolio("1000000"))
                .proposal().orElseThrow();
        OptionQuote unavailableOpeningQuote = quoteAt(
                LocalDate.of(2026, 7, 25), "4900", "-1.00",
                "0.00", "0.00", Instant.parse("2026-07-24T13:30:00Z"));

        var evaluation = strategy.evaluateOpenPosition(
                position,
                marketAt(unavailableOpeningQuote.timestamp(),
                        List.of(unavailableOpeningQuote)));

        assertThat(evaluation.action()).isEqualTo(PositionAction.HOLD);
        assertThat(evaluation.reason())
                .isEqualTo(PositionDecisionReason.MISSING_QUOTES);
        assertThat(evaluation.executableCloseDebit()).isEmpty();
        assertThat(strategy.directAskProfitTargetFills()).isZero();
        assertThat(strategy.inferredProfitTargetFills()).isZero();
    }

    @Test
    void askOnlyDoesNotInferAProfitTargetInsideTheSpread() {
        var askOnly = new WealthyOptionReplicationStrategy(
                "WO_PUT_065", "SPX", OptionType.PUT,
                0.065, 0.02, 0.50,
                WoProfitTargetFillMode.ASK_ONLY,
                72, 30, 20, 1, 4, null);
        OptionQuote entry = quote(
                LocalDate.of(2026, 7, 25), "4900", "-0.065",
                "1.00", "1.10");
        var position = askOnly.evaluate(
                market(List.of(entry)), portfolio("1000000"))
                .proposal().orElseThrow();
        OptionQuote inferredOnly = quoteAt(
                LocalDate.of(2026, 7, 25), "4900", "-0.010",
                "0.20", "0.32", Instant.parse("2026-07-24T16:00:00Z"));

        var evaluation = askOnly.evaluateOpenPosition(
                position,
                marketAt(inferredOnly.timestamp(), List.of(inferredOnly)));

        assertThat(evaluation.action()).isEqualTo(PositionAction.HOLD);
        assertThat(askOnly.askOnlyRejectedInferredProfitTargetFrames())
                .isEqualTo(1);
        assertThat(askOnly.inferredProfitTargetFills()).isZero();
    }

    @Test
    void recoveredExitOnlyOpeningFrameCannotProveProfitTargetFill() {
        OptionQuote entry = quote(
                LocalDate.of(2026, 7, 25), "4900", "-0.065",
                "1.00", "1.10");
        var position = strategy.evaluate(
                market(List.of(entry)), portfolio("1000000"))
                .proposal().orElseThrow();
        OptionQuote openingQuote = quoteAt(
                LocalDate.of(2026, 7, 25), "4900", "-0.010",
                "0.00", "0.20", Instant.parse("2026-07-24T13:30:00Z"));
        MarketSnapshot recoveredOpening = new MarketSnapshot(
                openingQuote.timestamp(), "SPX", new BigDecimal("4990"),
                new BigDecimal("20"), EventRiskLevel.NORMAL,
                List.of(openingQuote),
                com.optionsbacktester.domain.MarketFrameMode.EXIT_ONLY);

        var evaluation = strategy.evaluateOpenPosition(
                position, recoveredOpening);

        assertThat(evaluation.action()).isEqualTo(PositionAction.HOLD);
        assertThat(evaluation.executableCloseDebit().orElseThrow())
                .isEqualByComparingTo("0.20");
        assertThat(strategy.exitOnlyRejectedProfitTargetFrames())
                .isEqualTo(1);
        assertThat(strategy.directAskProfitTargetFills()).isZero();
    }

    @Test
    void ignoresVixAndEventRiskInReplicationMode() {
        OptionQuote quote = quote(
                LocalDate.of(2026, 7, 25), "4500", "-0.065", "5.00", "5.50");
        MarketSnapshot stressed = new MarketSnapshot(
                NOW, "SPX", new BigDecimal("5000"),
                new BigDecimal("80"), EventRiskLevel.BLOCKED, List.of(quote));

        assertThat(strategy.evaluate(stressed, portfolio("1000000")).proposal())
                .isPresent();
    }

    @Test
    void waitsUntilAfterNineThirtyFourNewYork() {
        Instant beforeEntry = Instant.parse("2026-07-24T13:30:00Z");
        OptionQuote quote = quoteAt(
                LocalDate.of(2026, 7, 25), "4900", "-0.065",
                "1.00", "1.10", beforeEntry);

        assertThat(strategy.evaluate(
                marketAt(beforeEntry, List.of(quote)), portfolio("1000000"))
                .proposal()).isEmpty();
    }

    @Test
    void modelsPublishedCallEntryTimingAndSixtyFivePercentSpreadFill() {
        var callStrategy = callStrategy();
        Instant opening = Instant.parse("2026-07-24T13:30:00Z");
        OptionQuote call = callQuoteAt(
                LocalDate.of(2026, 7, 25), "5100", "0.025",
                "1.00", "1.10", opening);

        var proposal = callStrategy.evaluate(
                marketAt(opening, List.of(call)), portfolio("1000000"))
                .proposal().orElseThrow();

        assertThat(proposal.creditPerSpread()).isEqualByComparingTo("1.0350");

        Instant threePm = Instant.parse("2026-07-24T19:00:00Z");
        OptionQuote lateCall = callQuoteAt(
                LocalDate.of(2026, 7, 25), "5100", "0.025",
                "1.00", "1.10", threePm);
        assertThat(callStrategy.evaluate(
                marketAt(threePm, List.of(lateCall)), portfolio("1000000"))
                .proposal()).isEmpty();
    }

    @Test
    void callSleeveDoesNotDoubleAtExpiration() {
        var callStrategy = callStrategy();
        OptionQuote call = callQuoteAt(
                LocalDate.of(2026, 7, 25), "5100", "0.025",
                "1.00", "1.10", NOW);
        var position = callStrategy.evaluate(
                market(List.of(call)), portfolio("1000000"))
                .proposal().orElseThrow();

        assertThat(callStrategy.canOpenAdditionalPosition(
                List.of(position),
                marketAt(Instant.parse("2026-07-25T19:50:00Z"), List.of())))
                .isFalse();
    }

    @Test
    void callSleeveCannotEnterFromRecoveredExitOnlyOpeningFrame() {
        var callStrategy = callStrategy();
        Instant opening = Instant.parse("2026-07-24T13:30:00Z");
        OptionQuote call = callQuoteAt(
                LocalDate.of(2026, 7, 25), "5100", "0.025",
                "1.00", "1.10", opening);
        MarketSnapshot exitOnly = new MarketSnapshot(
                opening, "SPX", new BigDecimal("5000"),
                new BigDecimal("20"), EventRiskLevel.NORMAL, List.of(call),
                com.optionsbacktester.domain.MarketFrameMode.EXIT_ONLY);

        assertThat(callStrategy.evaluate(exitOnly, portfolio("1000000"))
                .proposal()).isEmpty();
    }

    @Test
    void callProfitTargetAcceptsSmallAbsoluteSpreadButRejectsWideQuote() {
        var callStrategy = callStrategy();
        OptionQuote entry = callQuoteAt(
                LocalDate.of(2026, 7, 25), "5100", "0.025",
                "1.00", "1.10", NOW);
        var position = callStrategy.evaluate(
                market(List.of(entry)), portfolio("1000000"))
                .proposal().orElseThrow();

        Instant firstObservation = Instant.parse("2026-07-24T16:00:00Z");
        OptionQuote normalLowPremiumQuote = callQuoteAt(
                LocalDate.of(2026, 7, 25), "5100", "0.005",
                "0.12", "0.22", firstObservation);
        var accepted = callStrategy.evaluateOpenPosition(
                position,
                marketAt(firstObservation, List.of(normalLowPremiumQuote)));

        assertThat(accepted.action()).isEqualTo(PositionAction.CLOSE);
        assertThat(callStrategy.absoluteSpreadQualifiedProfitTargetFills())
                .isEqualTo(1);

        Instant secondObservation = Instant.parse("2026-07-24T17:00:00Z");
        OptionQuote genuinelyWideQuote = callQuoteAt(
                LocalDate.of(2026, 7, 25), "5100", "0.005",
                "0.05", "0.25", secondObservation);
        var rejected = callStrategy.evaluateOpenPosition(
                position, marketAt(secondObservation, List.of(genuinelyWideQuote)));

        assertThat(rejected.action()).isEqualTo(PositionAction.HOLD);
        assertThat(callStrategy.spreadRejectedProfitTargetFrames()).isEqualTo(1);
    }

    @Test
    void waivesCommissionAtFiveCentsOrLess() {
        assertThat(strategy.waiveExitCommission(new BigDecimal("0.05")))
                .isTrue();
        assertThat(strategy.waiveExitCommission(new BigDecimal("0.051")))
                .isFalse();
    }

    @Test
    void movesExpirationOverlapToTwelveFiftyOnAHalfDay() {
        LocalDate expiration = LocalDate.of(2025, 11, 28);
        Instant entryTime = Instant.parse("2025-11-26T15:00:00Z");
        OptionQuote entry = quoteAt(
                expiration, "4900", "-0.065", "1.00", "1.10",
                entryTime);
        var position = strategy.evaluate(
                marketAt(entryTime, List.of(entry)), portfolio("1000000"))
                .proposal().orElseThrow();

        assertThat(strategy.canOpenAdditionalPosition(
                List.of(position),
                marketAt(Instant.parse("2025-11-28T17:49:00Z"), List.of(),
                        java.time.LocalTime.of(13, 0))))
                .isFalse();
        assertThat(strategy.canOpenAdditionalPosition(
                List.of(position),
                marketAt(Instant.parse("2025-11-28T17:50:00Z"), List.of(),
                        java.time.LocalTime.of(13, 0))))
                .isTrue();
    }

    @Test
    void movesExpirationOverlapToThePriorSessionForAClosedExpiration() {
        LocalDate nominalExpiration = LocalDate.of(2025, 1, 9);
        LocalDate effectiveExpiration = LocalDate.of(2025, 1, 8);
        Instant entryTime = Instant.parse("2025-01-07T15:00:00Z");
        OptionQuote entry = quoteAt(
                nominalExpiration, "4900", "-0.065", "1.00", "1.10",
                entryTime);
        var position = strategy.evaluate(
                marketAt(entryTime, List.of(entry)), portfolio("1000000"))
                .proposal().orElseThrow();

        assertThat(strategy.canOpenAdditionalPosition(
                List.of(position),
                marketAt(Instant.parse("2025-01-08T20:50:00Z"), List.of()),
                expiration -> new ExpirationCutoff(
                        effectiveExpiration,
                        java.time.LocalTime.of(16, 0))))
                .isTrue();
    }

    private OptionQuote quote(
            LocalDate expiration,
            String strike,
            String delta,
            String bid,
            String ask
    ) {
        return quoteAt(expiration, strike, delta, bid, ask, NOW);
    }

    private OptionQuote quoteAt(
            LocalDate expiration,
            String strike,
            String delta,
            String bid,
            String ask,
            Instant timestamp
    ) {
        return new OptionQuote(
                new OptionContract(
                        "SPX", "SPXW", expiration,
                        new BigDecimal(strike), OptionType.PUT, 100),
                timestamp,
                new BigDecimal(bid),
                new BigDecimal(ask),
                new BigDecimal(delta),
                new BigDecimal("0.20"),
                new BigDecimal("5000")
        );
    }

    private WealthyOptionReplicationStrategy callStrategy() {
        return new WealthyOptionReplicationStrategy(
                "WO_CALL_025", "SPX", OptionType.CALL,
                0.025, 0.02, 0.50,
                WoProfitTargetFillMode.ASK_OR_LIQUID_60_PERCENT,
                80, 30, 20, 1, 4,
                null, java.time.LocalTime.of(15, 0), 65, false);
    }

    private OptionQuote callQuoteAt(
            LocalDate expiration,
            String strike,
            String delta,
            String bid,
            String ask,
            Instant timestamp
    ) {
        return new OptionQuote(
                new OptionContract(
                        "SPX", "SPXW", expiration,
                        new BigDecimal(strike), OptionType.CALL, 100),
                timestamp,
                new BigDecimal(bid),
                new BigDecimal(ask),
                new BigDecimal(delta),
                new BigDecimal("0.20"),
                new BigDecimal("5000")
        );
    }

    private MarketSnapshot market(List<OptionQuote> quotes) {
        return marketAt(NOW, quotes);
    }

    private MarketSnapshot marketAt(
            Instant timestamp,
            List<OptionQuote> quotes
    ) {
        return new MarketSnapshot(
                timestamp, "SPX", new BigDecimal("5000"),
                new BigDecimal("20"), EventRiskLevel.NORMAL, quotes);
    }

    private MarketSnapshot marketAt(
            Instant timestamp,
            List<OptionQuote> quotes,
            java.time.LocalTime sessionClose
    ) {
        return new MarketSnapshot(
                timestamp, "SPX", new BigDecimal("5000"),
                new BigDecimal("20"), EventRiskLevel.NORMAL, quotes,
                com.optionsbacktester.domain.MarketFrameMode.NORMAL,
                sessionClose);
    }

    private PortfolioSnapshot portfolio(String equity) {
        BigDecimal value = new BigDecimal(equity);
        return new PortfolioSnapshot(
                NOW, value, value, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
