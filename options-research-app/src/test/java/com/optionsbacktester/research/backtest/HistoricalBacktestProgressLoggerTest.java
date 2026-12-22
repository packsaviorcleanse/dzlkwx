// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.backtest;

import com.optionsbacktester.domain.EventRiskLevel;
import com.optionsbacktester.domain.MarketSnapshot;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HistoricalBacktestProgressLoggerTest {

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    @Test
    void logsAtStartAfterEachSixMonthIntervalAndOnCompletion() {
        List<String> messages = new ArrayList<>();
        List<MarketSnapshot> delegated = new ArrayList<>();
        var progress = new HistoricalBacktestProgressLogger(
                HistoricalBacktestStrategy.EARLY_RETIREMENT_NOW_PUTS_ONLY,
                LocalDate.of(2020, 1, 1),
                LocalDate.of(2021, 1, 31),
                delegated::add,
                messages::add);

        progress.accept(frame(LocalDate.of(2020, 6, 30)));
        assertThat(messages).singleElement()
                .satisfies(message -> assertThat(message)
                        .startsWith("BT START | EARLY_RETIREMENT_NOW_PUTS_ONLY | ")
                        .contains("2020-06-30 -> 2021-01-31")
                        .contains("| 0.0% | 0 frames |"));

        progress.accept(frame(LocalDate.of(2020, 7, 1)));
        progress.accept(frame(LocalDate.of(2021, 1, 1)));

        assertThat(messages).hasSize(3);
        assertThat(messages.get(1))
                .startsWith("BT 6M | EARLY_RETIREMENT_NOW_PUTS_ONLY | ")
                .contains("2020-07-01 -> 2021-01-31")
                .contains("| 2 frames |");
        assertThat(messages.get(2))
                .contains("2021-01-01 -> 2021-01-31")
                .contains("| 3 frames |");
        assertThat(delegated).hasSize(3);

        progress.complete();

        assertThat(messages).hasSize(4);
        assertThat(messages.get(3))
                .startsWith("BT DONE | EARLY_RETIREMENT_NOW_PUTS_ONLY | ")
                .contains("| 100.0% |")
                .contains("| 3 frames |");
    }

    private MarketSnapshot frame(LocalDate date) {
        return new MarketSnapshot(
                date.atTime(LocalTime.NOON).atZone(NEW_YORK).toInstant(),
                "SPXW", new BigDecimal("6000"), new BigDecimal("20"),
                EventRiskLevel.NORMAL, List.of());
    }
}
