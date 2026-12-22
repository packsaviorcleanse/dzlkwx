// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.vix;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class CboeVixImportServiceTest {

    @Test
    void defaultHistoryStartsOnFirstDayOfTheYearTenYearsAgo() {
        assertThat(CboeVixImportService.defaultStartDate(
                LocalDate.of(2026, 8, 6), 10))
                .isEqualTo(LocalDate.of(2016, 1, 1));
    }
}
