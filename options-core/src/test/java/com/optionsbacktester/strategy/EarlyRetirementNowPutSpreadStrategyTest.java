// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.strategy;

import com.optionsbacktester.backtest.BacktestEngine;
import com.optionsbacktester.backtest.BacktestSettings;
import com.optionsbacktester.domain.EventRiskLevel;
import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.OptionContract;
import com.optionsbacktester.domain.OptionQuote;
import com.optionsbacktester.domain.OptionType;
import com.optionsbacktester.domain.OrderAction;
import com.optionsbacktester.domain.PortfolioSnapshot;
import com.optionsbacktester.domain.PositionAction;
import com.optionsbacktester.risk.RiskEngine;
import com.optionsbacktester.risk.RiskPolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EarlyRetirementNowPutSpreadStrategyTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 7, 20);
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);

    @Test
    void opensDefinedRiskSpreadAndSizesFromMaximumLoss() {
        var strategy = strategy();
        Instant close = Instant.parse("2026-07-20T19:30:00Z");

        var proposal = strategy.evaluate(
                market(close, "6000", List.of(
                        quote(close, TUESDAY, "5800", "-0.0032",
                                "0.15", "0.20"),
                        quote(close, TUESDAY, "5775", "-0.0020",
                                "0.03", "0.05")
                )), portfolio(close)).proposal().orElseThrow();

        assertThat(proposal.strategyId()).isEqualTo(
                EarlyRetirementNowPutSpreadStrategy.STRATEGY_ID);
        assertThat(proposal.quantity()).isEqualTo(1);
        assertThat(proposal.creditPerSpread()).isEqualByComparingTo("0.10");
        assertThat(proposal.maximumLossUsd())
                .isEqualByComparingTo("2490.00");
        assertThat(proposal.legs()).hasSize(2);
        assertThat(proposal.legs()).extracting(leg -> leg.action())
                .containsExactly(OrderAction.SELL, OrderAction.BUY);
        assertThat(proposal.legs().get(1).contract().strike())
                .isEqualByComparingTo("5775");
    }

    @Test
    void opensDefinedRiskSpreadForXsp() {
        var strategy = strategy("XSP", "2.5");
        Instant close = Instant.parse("2026-07-20T19:30:00Z");

        var proposal = strategy.evaluate(
                market(close, "XSP", "600", List.of(
                        quote(close, "XSP", TUESDAY, "580", "-0.0032",
                                "0.15", "0.20"),
                        quote(close, "XSP", TUESDAY, "577.5", "-0.0020",
                                "0.03", "0.05")
                )), portfolio(close)).proposal().orElseThrow();

        assertThat(proposal.legs()).extracting(leg ->
                        leg.contract().symbol())
                .containsOnly("XSP");
        assertThat(proposal.quantity()).isEqualTo(10);
        assertThat(proposal.maximumLossUsd())
                .isEqualByComparingTo("2400.00");
    }

    @Test
    void rejectsSpreadBelowMinimumNetCredit() {
        var strategy = strategy();
        Instant close = Instant.parse("2026-07-20T19:30:00Z");

        assertThat(strategy.evaluate(
                market(close, "6000", List.of(
                        quote(close, TUESDAY, "5800", "-0.0032",
                                "0.15", "0.20"),
                        quote(close, TUESDAY, "5775", "-0.0020",
                                "0.05", "0.10")
                )), portfolio(close)).proposal()).isEmpty();
    }

    @Test
    void closesBothLegsWhenShortPutStopFills() {
        var strategy = strategy();
        Instant close = Instant.parse("2026-07-20T19:30:00Z");
        var position = strategy.evaluate(
                market(close, "6000", List.of(
                        quote(close, TUESDAY, "5800", "-0.0032",
                                "0.15", "0.20"),
                        quote(close, TUESDAY, "5775", "-0.0020",
                                "0.03", "0.05")
                )), portfolio(close)).proposal().orElseThrow();
        Instant later = Instant.parse("2026-07-21T13:30:00Z");

        var evaluation = strategy.evaluateOpenPosition(
                position,
                market(later, "5850", List.of(
                        quote(later, TUESDAY, "5800", "-0.10",
                                "2.20", "2.30"),
                        quote(later, TUESDAY, "5775", "-0.07",
                                "0.40", "0.50")
                )));

        assertThat(evaluation.action()).isEqualTo(PositionAction.CLOSE);
        assertThat(evaluation.executableCloseDebit().orElseThrow())
                .isEqualByComparingTo("1.90");
    }

    @Test
    void settlementUsesBothLegsAndKeepsProfitBounded() {
        var engine = new BacktestEngine(strategy());
        Instant close = Instant.parse("2026-07-20T19:30:00Z");
        Instant settlement = Instant.parse("2026-07-21T20:00:00Z");

        var report = engine.run(List.of(
                market(close, "6000", List.of(
                        quote(close, TUESDAY, "5800", "-0.0032",
                                "0.15", "0.20"),
                        quote(close, TUESDAY, "5775", "-0.0020",
                                "0.03", "0.05")
                )),
                market(settlement, "5700", List.of())
        ), new BacktestSettings(
                new BigDecimal("50000"), BigDecimal.ZERO, 40));

        assertThat(report.trades()).isEqualTo(1);
        assertThat(report.netPnl()).isEqualByComparingTo("-2490.00");
        assertThat(report.tradeLog().get(0).longContract()).isNotNull();
    }

    private EarlyRetirementNowPutSpreadStrategy strategy() {
        return strategy("SPXW", "25");
    }

    private EarlyRetirementNowPutSpreadStrategy strategy(
            String underlying,
            String spreadWidth
    ) {
        return new EarlyRetirementNowPutSpreadStrategy(
                underlying, new BigDecimal("0.15"),
                0.0032, 0.01, 2.0,
                BigDecimal.ZERO, 0, false,
                new BigDecimal(spreadWidth), new BigDecimal("0.10"),
                15, 3, new BigDecimal(
                        underlying.equals("XSP") ? "0.01" : "0.05"),
                new RiskPolicy(5, 100, 100, 0, 100, 10),
                new RiskEngine());
    }

    private PortfolioSnapshot portfolio(Instant timestamp) {
        return new PortfolioSnapshot(
                timestamp, new BigDecimal("50000"),
                new BigDecimal("20000"), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private MarketSnapshot market(
            Instant timestamp,
            String underlyingPrice,
            List<OptionQuote> quotes
    ) {
        return market(timestamp, "SPXW", underlyingPrice, quotes);
    }

    private MarketSnapshot market(
            Instant timestamp,
            String underlying,
            String underlyingPrice,
            List<OptionQuote> quotes
    ) {
        return new MarketSnapshot(
                timestamp, underlying, new BigDecimal(underlyingPrice),
                new BigDecimal("20"), EventRiskLevel.NORMAL, quotes);
    }

    private OptionQuote quote(
            Instant timestamp,
            LocalDate expiration,
            String strike,
            String delta,
            String bid,
            String ask
    ) {
        return quote(timestamp, "SPXW", expiration, strike, delta, bid, ask);
    }

    private OptionQuote quote(
            Instant timestamp,
            String underlying,
            LocalDate expiration,
            String strike,
            String delta,
            String bid,
            String ask
    ) {
        return new OptionQuote(
                new OptionContract(
                        underlying, underlying, expiration,
                        new BigDecimal(strike), OptionType.PUT, 100),
                timestamp, new BigDecimal(bid), new BigDecimal(ask),
                new BigDecimal(delta), new BigDecimal("0.30"),
                new BigDecimal("6000"));
    }
}
