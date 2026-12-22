// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.backtest;

import com.optionsbacktester.domain.EventRiskLevel;
import com.optionsbacktester.domain.ExpirationCutoff;
import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.MarketFrameMode;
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
import com.optionsbacktester.strategy.OptionsStrategy;
import com.optionsbacktester.strategy.WealthyOptionReplicationStrategy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class BacktestEngineTest {

    private static final LocalDate EXPIRATION = LocalDate.of(2026, 7, 27);
    private static final OptionContract SHORT = contract("590");
    private static final OptionContract LONG = contract("585");

    private final BacktestEngine engine = new BacktestEngine(strategy());
    private final BacktestSettings settings = new BacktestSettings(
            new BigDecimal("100000"),
            new BigDecimal("1.00"),
            60
    );

    @Test
    void closesAtProfitTargetUsingExecutableBidAskPrices() {
        BacktestReport report = engine.run(
                List.of(
                        frame(
                                "2026-07-24T15:00:00Z",
                                "600",
                                List.of(
                                        quote(SHORT, "-0.064", "0.50", "0.55", "2026-07-24T15:00:00Z"),
                                        quote(LONG, "-0.030", "0.15", "0.20", "2026-07-24T15:00:00Z")
                                )
                        ),
                        frame(
                                "2026-07-24T16:00:00Z",
                                "601",
                                List.of(
                                        quote(SHORT, "-0.010", "0.08", "0.13", "2026-07-24T16:00:00Z"),
                                        quote(LONG, "-0.005", "0.04", "0.06", "2026-07-24T16:00:00Z")
                                )
                        ),
                        frame("2026-07-24T17:00:00Z", "602", List.of())
                ),
                settings
        );

        assertThat(report.trades()).isEqualTo(1);
        assertThat(report.winners()).isEqualTo(1);
        assertThat(report.netPnl()).isEqualByComparingTo("17.00");
        assertThat(report.totalCommissions()).isEqualByComparingTo("4.00");
        assertThat(report.tradeLog().get(0).exitReason())
                .isEqualTo(BacktestExitReason.PROFIT_TARGET);
        assertThat(report.tradeLog().get(0).exitDebitPerSpread())
                .isEqualByComparingTo("0.0900");
    }

    @Test
    void nonPositiveShortAskCannotAuthorizeAnyStrategyExit() {
        BacktestReport report = engine.run(
                List.of(
                        frame(
                                "2026-07-24T15:00:00Z",
                                "600",
                                List.of(
                                        quote(SHORT, "-0.064", "0.50", "0.55", "2026-07-24T15:00:00Z"),
                                        quote(LONG, "-0.030", "0.15", "0.20", "2026-07-24T15:00:00Z")
                                )
                        ),
                        frame(
                                "2026-07-24T16:00:00Z",
                                "601",
                                List.of(
                                        quote(SHORT, "-0.010", "0.00", "0.00", "2026-07-24T16:00:00Z"),
                                        quote(LONG, "-0.005", "0.10", "0.12", "2026-07-24T16:00:00Z")
                                )
                        ),
                        frame("2026-07-27T20:01:00Z", "600", List.of())
                ),
                settings
        );

        assertThat(report.trades()).isEqualTo(1);
        assertThat(report.tradeLog().get(0).exitReason())
                .isEqualTo(BacktestExitReason.EXPIRATION);
    }

    @Test
    void settlesAFullWidthLossAtExpiration() {
        BacktestReport report = engine.run(
                List.of(
                        frame(
                                "2026-07-24T15:00:00Z",
                                "600",
                                List.of(
                                        quote(SHORT, "-0.064", "0.50", "0.55", "2026-07-24T15:00:00Z"),
                                        quote(LONG, "-0.030", "0.15", "0.20", "2026-07-24T15:00:00Z")
                                )
                        ),
                        frame("2026-07-27T20:01:00Z", "584", List.of())
                ),
                settings
        );

        assertThat(report.trades()).isEqualTo(1);
        assertThat(report.losers()).isEqualTo(1);
        assertThat(report.netPnl()).isEqualByComparingTo("-472.00");
        assertThat(report.tradeLog().get(0).grossPnl()).isEqualByComparingTo("-470.00");
        assertThat(report.tradeLog().get(0).exitReason())
                .isEqualTo(BacktestExitReason.EXPIRATION);
    }

    @Test
    void estimatesSettlementWhenTheExpirationSessionIsMissing() {
        BacktestReport report = engine.run(
                List.of(
                        frame(
                                "2026-07-24T15:00:00Z",
                                "600",
                                List.of(
                                        quote(SHORT, "-0.064", "0.50", "0.55",
                                                "2026-07-24T15:00:00Z"),
                                        quote(LONG, "-0.030", "0.15", "0.20",
                                                "2026-07-24T15:00:00Z")
                                )
                        ),
                        frame("2026-07-28T13:35:00Z", "580", List.of())
                ),
                settings
        );

        assertThat(report.trades()).isEqualTo(1);
        assertThat(report.tradeLog().get(0).exitReason())
                .isEqualTo(BacktestExitReason.ESTIMATED_EXPIRATION);
        assertThat(report.tradeLog().get(0).closedAt())
                .isEqualTo(Instant.parse("2026-07-27T20:00:00Z"));
        assertThat(report.tradeLog().get(0).exitDebitPerSpread())
                .isEqualByComparingTo("0.0000");
        assertThat(report.warnings())
                .anyMatch(warning -> warning.contains(
                        "expiration settlements were estimated"));
    }

    @Test
    void settlesOnThePriorSessionWhenNominalExpirationIsClosed() {
        LocalDate effectiveExpiration = LocalDate.of(2026, 7, 24);
        BacktestEngine closedExpirationEngine = new BacktestEngine(
                List.of(strategy()),
                expiration -> new ExpirationCutoff(
                        effectiveExpiration, java.time.LocalTime.of(16, 0)));

        BacktestReport report = closedExpirationEngine.run(
                List.of(
                        frame(
                                "2026-07-24T15:00:00Z",
                                "600",
                                List.of(
                                        quote(SHORT, "-0.064", "0.50", "0.55",
                                                "2026-07-24T15:00:00Z"),
                                        quote(LONG, "-0.030", "0.15", "0.20",
                                                "2026-07-24T15:00:00Z")
                                )
                        ),
                        frame("2026-07-24T20:00:00Z", "584", List.of())
                ),
                settings
        );

        assertThat(report.trades()).isEqualTo(1);
        assertThat(report.tradeLog().get(0).closedAt())
                .isEqualTo(Instant.parse("2026-07-24T20:00:00Z"));
        assertThat(report.tradeLog().get(0).exitReason())
                .isEqualTo(BacktestExitReason.EXPIRATION);
    }

    @Test
    void supportsIndependentConcurrentStrategySleeves() {
        var low = new WealthyOptionReplicationStrategy(
                "PUT_055", "XSP", OptionType.PUT,
                0.055, 74, 25, 20, 1, 4, null);
        var high = new WealthyOptionReplicationStrategy(
                "PUT_075", "XSP", OptionType.PUT,
                0.075, 69, 25, 20, 1, 4, null);
        OptionContract lowContract = contract("588");
        OptionContract highContract = contract("592");
        BacktestEngine concurrent = new BacktestEngine(List.of(low, high));

        BacktestReport report = concurrent.run(List.of(
                frame("2026-07-24T15:00:00Z", "600", List.of(
                        quote(lowContract, "-0.055", "0.50", "0.55", "2026-07-24T15:00:00Z"),
                        quote(highContract, "-0.075", "0.70", "0.75", "2026-07-24T15:00:00Z")
                )),
                frame("2026-07-24T16:00:00Z", "601", List.of(
                        quote(lowContract, "-0.010", "0.10", "0.12", "2026-07-24T16:00:00Z"),
                        quote(highContract, "-0.010", "0.15", "0.20", "2026-07-24T16:00:00Z")
                )),
                frame("2026-07-24T17:00:00Z", "602", List.of())
        ), new BacktestSettings(
                new BigDecimal("1000000"), BigDecimal.ZERO, 100));

        assertThat(report.trades()).isEqualTo(2);
        assertThat(report.tradeLog()).extracting(BacktestTrade::strategyId)
                .containsExactlyInAnyOrder("PUT_055", "PUT_075");
        assertThat(report.tradeLog()).allMatch(trade ->
                trade.exitReason() == BacktestExitReason.PROFIT_TARGET);
    }

    @Test
    void reportsSlippageSeparatelyFromCommissions() {
        BacktestReport report = engine.run(
                List.of(
                        frame("2026-07-24T15:00:00Z", "600", List.of(
                                quote(SHORT, "-0.064", "0.50", "0.55", "2026-07-24T15:00:00Z"),
                                quote(LONG, "-0.030", "0.15", "0.20", "2026-07-24T15:00:00Z")
                        )),
                        frame("2026-07-24T16:00:00Z", "601", List.of(
                                quote(SHORT, "-0.010", "0.08", "0.13", "2026-07-24T16:00:00Z"),
                                quote(LONG, "-0.005", "0.04", "0.06", "2026-07-24T16:00:00Z")
                        )),
                        frame("2026-07-24T17:00:00Z", "602", List.of())
                ),
                new BacktestSettings(
                        new BigDecimal("100000"), BigDecimal.ZERO,
                        new BigDecimal("0.25"), 60)
        );

        assertThat(report.totalCommissions()).isEqualByComparingTo("0.00");
        assertThat(report.totalSlippage()).isEqualByComparingTo("1.00");
        assertThat(report.tradeLog().get(0).grossPnl())
                .isEqualByComparingTo("21.00");
        assertThat(report.tradeLog().get(0).netPnl())
                .isEqualByComparingTo("20.00");
    }

    @Test
    void wealthyOptionOpensReplacementAtThreeFiftyBeforeExpiry() {
        var replication = new WealthyOptionReplicationStrategy(
                "PUT_065", "XSP", OptionType.PUT,
                0.065, 72, 30, 20, 1, 4, null);
        BacktestEngine overlapEngine = new BacktestEngine(replication);
        OptionContract expiring = contract("590", EXPIRATION);
        OptionContract replacement = contract(
                "585", EXPIRATION.plusDays(1));

        BacktestReport report = overlapEngine.run(List.of(
                frame("2026-07-24T15:00:00Z", "600", List.of(
                        quote(expiring, "-0.065", "0.50", "0.60",
                                "2026-07-24T15:00:00Z")
                )),
                frame("2026-07-27T19:50:00Z", "588", List.of(
                        quote(expiring, "-0.30", "2.00", "2.10",
                                "2026-07-27T19:50:00Z"),
                        quote(replacement, "-0.065", "0.70", "0.80",
                                "2026-07-27T19:50:00Z")
                )),
                frame("2026-07-27T20:00:00Z", "588", List.of(
                        quote(expiring, "-0.30", "2.00", "2.10",
                                "2026-07-27T20:00:00Z"),
                        quote(replacement, "-0.060", "0.65", "0.75",
                                "2026-07-27T20:00:00Z")
                )),
                frame("2026-07-27T20:05:00Z", "588", List.of(
                        quote(replacement, "-0.060", "0.65", "0.75",
                                "2026-07-27T20:05:00Z")
                ))
        ), new BacktestSettings(
                new BigDecimal("1000000"), BigDecimal.ZERO, 100));

        assertThat(report.trades()).isEqualTo(2);
        assertThat(report.tradeLog()).extracting(BacktestTrade::openedAt)
                .contains(Instant.parse("2026-07-27T19:50:00Z"));
        assertThat(report.tradeLog()).extracting(BacktestTrade::exitReason)
                .contains(BacktestExitReason.EXPIRATION,
                        BacktestExitReason.END_OF_DATA);
    }

    @Test
    void wealthyOptionWaivesCheapBuyToCloseCommission() {
        var replication = new WealthyOptionReplicationStrategy(
                "PUT_065", "XSP", OptionType.PUT,
                0.065, 72, 30, 20, 1, 4, null);
        BacktestEngine commissionEngine = new BacktestEngine(replication);

        BacktestReport report = commissionEngine.run(List.of(
                frame("2026-07-24T15:00:00Z", "600", List.of(
                        quote(SHORT, "-0.065", "0.10", "0.15",
                                "2026-07-24T15:00:00Z")
                )),
                frame("2026-07-24T16:00:00Z", "601", List.of(
                        quote(SHORT, "-0.010", "0.02", "0.03",
                                "2026-07-24T16:00:00Z")
                )),
                frame("2026-07-24T16:05:00Z", "601", List.of())
        ), new BacktestSettings(
                new BigDecimal("1000000"), BigDecimal.ONE, 100));

        BacktestTrade trade = report.tradeLog().get(0);
        assertThat(trade.exitReason()).isEqualTo(
                BacktestExitReason.PROFIT_TARGET);
        assertThat(trade.commissions()).isEqualByComparingTo(
                BigDecimal.valueOf(trade.quantity()));
    }

    @Test
    void wealthyOptionReentersOnNextFrameAfterOneMinuteDelay() {
        var replication = new WealthyOptionReplicationStrategy(
                "PUT_065", "XSP", OptionType.PUT,
                0.065, 72, 30, 20, 1, 4, null);
        BacktestEngine reentryEngine = new BacktestEngine(replication);

        BacktestReport report = reentryEngine.run(List.of(
                frame("2026-07-24T15:00:00Z", "600", List.of(
                        quote(SHORT, "-0.065", "0.50", "0.60",
                                "2026-07-24T15:00:00Z")
                )),
                frame("2026-07-24T16:00:00Z", "601", List.of(
                        quote(SHORT, "-0.010", "0.02", "0.03",
                                "2026-07-24T16:00:00Z")
                )),
                frame("2026-07-24T16:05:00Z", "601", List.of(
                        quote(SHORT, "-0.065", "0.50", "0.60",
                                "2026-07-24T16:05:00Z")
                )),
                frame("2026-07-24T16:10:00Z", "601", List.of(
                        quote(SHORT, "-0.065", "0.50", "0.60",
                                "2026-07-24T16:10:00Z")
                ))
        ), new BacktestSettings(
                new BigDecimal("1000000"), BigDecimal.ZERO, 100));

        assertThat(report.trades()).isEqualTo(2);
        assertThat(report.tradeLog()).extracting(BacktestTrade::openedAt)
                .containsExactly(
                        Instant.parse("2026-07-24T15:00:00Z"),
                        Instant.parse("2026-07-24T16:05:00Z"));
    }

    @Test
    void exitOnlyFrameCannotProveAProfitTargetOrOpenAReplacement() {
        var replication = new WealthyOptionReplicationStrategy(
                "PUT_065", "XSP", OptionType.PUT,
                0.065, 72, 30, 20, 1, 4, null);
        BacktestEngine exitOnlyEngine = new BacktestEngine(replication);

        BacktestReport report = exitOnlyEngine.run(List.of(
                frame("2026-07-24T15:00:00Z", "600", List.of(
                        quote(SHORT, "-0.065", "0.50", "0.60",
                                "2026-07-24T15:00:00Z")
                )),
                frame("2026-07-24T16:00:00Z", "601", List.of(
                        quote(SHORT, "-0.010", "0.02", "0.03",
                                "2026-07-24T16:00:00Z")
                ), MarketFrameMode.EXIT_ONLY),
                frame("2026-07-24T16:05:00Z", "601", List.of(
                        quote(SHORT, "-0.065", "0.50", "0.60",
                                "2026-07-24T16:05:00Z")
                )),
                frame("2026-07-24T16:10:00Z", "601", List.of(
                        quote(SHORT, "-0.065", "0.50", "0.60",
                                "2026-07-24T16:10:00Z")
                ))
        ), new BacktestSettings(
                new BigDecimal("1000000"), BigDecimal.ZERO, 100));

        assertThat(report.tradeLog()).extracting(BacktestTrade::openedAt)
                .containsExactly(Instant.parse("2026-07-24T15:00:00Z"));
        assertThat(report.tradeLog().get(0).closedAt())
                .isEqualTo(Instant.parse("2026-07-24T16:10:00Z"));
    }

    @Test
    void settlesAtOnePmOnAnEarlyCloseSession() {
        LocalDate earlyClose = LocalDate.of(2025, 11, 28);
        OptionContract expiring = contract("590", earlyClose);
        var replication = new WealthyOptionReplicationStrategy(
                "PUT_065", "XSP", OptionType.PUT,
                0.065, 72, 30, 20, 1, 4, null);

        BacktestReport report = new BacktestEngine(replication).run(List.of(
                frame("2025-11-26T15:00:00Z", "600", List.of(
                        quote(expiring, "-0.065", "0.50", "0.60",
                                "2025-11-26T15:00:00Z")
                )),
                frame("2025-11-28T18:00:00Z", "580", List.of(),
                        MarketFrameMode.EXIT_ONLY)
        ), new BacktestSettings(
                new BigDecimal("1000000"), BigDecimal.ZERO, 100));

        assertThat(report.tradeLog()).hasSize(1);
        assertThat(report.tradeLog().get(0).closedAt())
                .isEqualTo(Instant.parse("2025-11-28T18:00:00Z"));
        assertThat(report.tradeLog().get(0).exitReason())
                .isEqualTo(BacktestExitReason.EXPIRATION);
    }

    private static OptionsStrategy strategy() {
        return new FixedSpreadTestStrategy();
    }

    private static final class FixedSpreadTestStrategy
            implements OptionsStrategy {

        @Override
        public StrategyEvaluation evaluate(
                MarketSnapshot market,
                PortfolioSnapshot portfolio
        ) {
            Optional<OptionQuote> shortQuote = quoteFor(market, SHORT);
            Optional<OptionQuote> longQuote = quoteFor(market, LONG);
            if (shortQuote.isEmpty() || longQuote.isEmpty()) {
                return StrategyEvaluation.skipped("Test contracts unavailable");
            }
            BigDecimal credit = shortQuote.orElseThrow().bid()
                    .subtract(longQuote.orElseThrow().ask());
            BigDecimal targetProfit = credit
                    .multiply(BigDecimal.valueOf(100))
                    .multiply(new BigDecimal("0.70"));
            return StrategyEvaluation.proposed(new TradeProposal(
                    "FIXED_SPREAD_TEST",
                    market.timestamp(),
                    List.of(
                            new TradeLeg(OrderAction.SELL, SHORT,
                                    shortQuote.orElseThrow().bid()),
                            new TradeLeg(OrderAction.BUY, LONG,
                                    longQuote.orElseThrow().ask())
                    ),
                    1,
                    credit,
                    new BigDecimal("470"),
                    targetProfit,
                    "Deterministic spread fixture"
            ));
        }

        @Override
        public PositionEvaluation evaluateOpenPosition(
                TradeProposal position,
                MarketSnapshot market
        ) {
            Optional<OptionQuote> shortQuote = quoteFor(market, SHORT);
            Optional<OptionQuote> longQuote = quoteFor(market, LONG);
            if (shortQuote.isEmpty() || longQuote.isEmpty()) {
                return PositionEvaluation.missingQuotes();
            }
            BigDecimal debit = shortQuote.orElseThrow().ask()
                    .subtract(longQuote.orElseThrow().bid());
            BigDecimal targetDebit = position.creditPerSpread()
                    .subtract(position.targetProfitUsd()
                            .divide(BigDecimal.valueOf(100)));
            if (debit.compareTo(targetDebit) <= 0) {
                return new PositionEvaluation(
                        PositionAction.CLOSE,
                        PositionDecisionReason.PROFIT_TARGET,
                        Optional.of(debit),
                        Optional.empty(),
                        "Deterministic profit target"
                );
            }
            return new PositionEvaluation(
                    PositionAction.HOLD,
                    PositionDecisionReason.NO_EXIT_TRIGGER,
                    Optional.of(debit),
                    Optional.empty(),
                    "Target not reached"
            );
        }

        private static Optional<OptionQuote> quoteFor(
                MarketSnapshot market,
                OptionContract contract
        ) {
            return market.optionChain().stream()
                    .filter(quote -> quote.contract().equals(contract))
                    .findFirst();
        }
    }

    private static OptionContract contract(String strike) {
        return contract(strike, EXPIRATION);
    }

    private static OptionContract contract(
            String strike,
            LocalDate expiration
    ) {
        return new OptionContract(
                "XSP",
                "XSP",
                expiration,
                new BigDecimal(strike),
                OptionType.PUT,
                100
        );
    }

    private static OptionQuote quote(
            OptionContract contract,
            String delta,
            String bid,
            String ask,
            String timestamp
    ) {
        return new OptionQuote(
                contract,
                Instant.parse(timestamp),
                new BigDecimal(bid),
                new BigDecimal(ask),
                new BigDecimal(delta),
                new BigDecimal("0.25"),
                new BigDecimal("600")
        );
    }

    private static MarketSnapshot frame(
            String timestamp,
            String underlyingPrice,
            List<OptionQuote> quotes
    ) {
        return new MarketSnapshot(
                Instant.parse(timestamp),
                "XSP",
                new BigDecimal(underlyingPrice),
                new BigDecimal("18"),
                EventRiskLevel.NORMAL,
                quotes
        );
    }

    private static MarketSnapshot frame(
            String timestamp,
            String underlyingPrice,
            List<OptionQuote> quotes,
            MarketFrameMode mode
    ) {
        return new MarketSnapshot(
                Instant.parse(timestamp),
                "XSP",
                new BigDecimal(underlyingPrice),
                new BigDecimal("18"),
                EventRiskLevel.NORMAL,
                quotes,
                mode
        );
    }
}
