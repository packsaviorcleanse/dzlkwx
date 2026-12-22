// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.vix;

import java.time.LocalDate;

public record CboeVixImportRequest(
        LocalDate startDate,
        LocalDate endDate
) {
}
