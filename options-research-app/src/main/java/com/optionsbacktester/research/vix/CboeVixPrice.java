package com.optionsbacktester.research.vix;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record CboeVixPrice(
        LocalDate priceDate,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close,
        Instant importedAt
) {
}
