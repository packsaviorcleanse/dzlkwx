// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.backtest;

import com.optionsbacktester.domain.EventRiskLevel;
import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.OptionContract;
import com.optionsbacktester.domain.OptionQuote;
import com.optionsbacktester.domain.OptionType;
import com.optionsbacktester.domain.OrderAction;
import com.optionsbacktester.domain.TradeLeg;
import com.optionsbacktester.domain.TradeProposal;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OpenSpreadTest {

    private static final Instant NOW = Instant.parse("2026-07-24T15:00:00Z");
    private static final OptionContract SHORT = contract("590");
    private static final OptionContract LONG = contract("585");

    @Test
    void nonPositiveShortAskIsUnavailableForNakedPosition() {
        OpenSpread position = openPosition(List.of(
                new TradeLeg(OrderAction.SELL, SHORT,
                        new BigDecimal("0.50"))));

        assertThat(position.executableCloseDebit(market(List.of(
                quote(SHORT, "0.00", "0.00"))))).isEmpty();
    }

    @Test
    void nonPositiveShortAskIsUnavailableForDefinedRiskSpread() {
        OpenSpread position = openPosition(List.of(
                new TradeLeg(OrderAction.SELL, SHORT,
                        new BigDecimal("0.50")),
                new TradeLeg(OrderAction.BUY, LONG,
                        new BigDecimal("0.20"))));

        assertThat(position.executableCloseDebit(market(List.of(
                quote(SHORT, "0.00", "0.00"),
                quote(LONG, "0.10", "0.15"))))).isEmpty();
    }

    @Test
    void zeroShortBidWithPositiveAskRemainsUsable() {
        OpenSpread position = openPosition(List.of(
                new TradeLeg(OrderAction.SELL, SHORT,
                        new BigDecimal("0.50"))));

        assertThat(position.executableCloseDebit(market(List.of(
                quote(SHORT, "0.00", "0.01")))))
                .contains(new BigDecimal("0.01"));
    }

    private OpenSpread openPosition(List<TradeLeg> legs) {
        return OpenSpread.from(new TradeProposal(
                "TEST", NOW, legs, 1, new BigDecimal("0.30"),
                new BigDecimal("500"), new BigDecimal("20"), "test"),
                BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private MarketSnapshot market(List<OptionQuote> quotes) {
        return new MarketSnapshot(
                NOW, "XSP", new BigDecimal("600"),
                new BigDecimal("18"), EventRiskLevel.NORMAL, quotes);
    }

    private static OptionContract contract(String strike) {
        return new OptionContract(
                "XSP", "XSP", LocalDate.of(2026, 7, 27),
                new BigDecimal(strike), OptionType.PUT, 100);
    }

    private static OptionQuote quote(
            OptionContract contract,
            String bid,
            String ask
    ) {
        return new OptionQuote(
                contract, NOW, new BigDecimal(bid), new BigDecimal(ask),
                new BigDecimal("-0.05"), new BigDecimal("0.25"),
                new BigDecimal("600"));
    }
}
