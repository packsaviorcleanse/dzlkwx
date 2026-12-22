// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

class CboeSessionCalendarTest {

    @Test
    void distinguishesRegularEarlyAndClosedSessions() {
        assertThat(CboeSessionCalendar.session(
                LocalDate.of(2025, 11, 26)).orElseThrow().close())
                .isEqualTo(LocalTime.of(16, 0));
        assertThat(CboeSessionCalendar.session(
                LocalDate.of(2025, 11, 28)).orElseThrow().close())
                .isEqualTo(LocalTime.of(13, 0));
        assertThat(CboeSessionCalendar.session(
                LocalDate.of(2025, 11, 27))).isEmpty();
    }

    @Test
    void includesSpecialExchangeClosures() {
        assertThat(CboeSessionCalendar.session(
                LocalDate.of(2018, 12, 5))).isEmpty();
        assertThat(CboeSessionCalendar.session(
                LocalDate.of(2025, 1, 9))).isEmpty();
    }
}
