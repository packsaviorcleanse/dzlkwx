// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.risk;

import java.math.BigDecimal;
import java.util.List;

public record RiskAssessment(
        boolean allowed,
        int maximumQuantity,
        BigDecimal riskBudgetUsd,
        List<String> reasons
) {
    public RiskAssessment {
        reasons = List.copyOf(reasons);
    }

    public static RiskAssessment blocked(BigDecimal budget, String reason) {
        return new RiskAssessment(false, 0, budget, List.of(reason));
    }
}
