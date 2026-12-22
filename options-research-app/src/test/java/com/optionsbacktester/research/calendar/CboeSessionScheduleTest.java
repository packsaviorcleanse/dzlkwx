// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.calendar;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

class CboeSessionScheduleTest {

    @Test
    void resolvesAClosedNominalExpirationToThePriorOpenSession() {
        var sessions = new TreeMap<LocalDate, CboeOptionSession>();
        sessions.put(
                LocalDate.of(2018, 12, 4),
                new CboeOptionSession(
                        LocalDate.of(2018, 12, 4),
                        CboeSessionStatus.OPEN,
                        LocalTime.of(9, 30),
                        LocalTime.of(16, 0)));
        sessions.put(
                LocalDate.of(2018, 12, 5),
                new CboeOptionSession(
                        LocalDate.of(2018, 12, 5),
                        CboeSessionStatus.CLOSED,
                        null,
                        null));

        var cutoff = new CboeSessionSchedule(sessions)
                .expirationCutoff(LocalDate.of(2018, 12, 5));

        assertThat(cutoff.sessionDate())
                .isEqualTo(LocalDate.of(2018, 12, 4));
        assertThat(cutoff.close()).isEqualTo(LocalTime.of(16, 0));
    }
}
