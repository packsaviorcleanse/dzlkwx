// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

public record PositionEvaluation(
        PositionAction action,
        PositionDecisionReason reason,
        Optional<BigDecimal> executableCloseDebit,
        Optional<BigDecimal> unrealizedPnlUsd,
        String explanation
) {
    public PositionEvaluation {
        Objects.requireNonNull(action, "action is required");
        Objects.requireNonNull(reason, "reason is required");
        executableCloseDebit = Objects.requireNonNull(
                executableCloseDebit,
                "executableCloseDebit is required"
        );
        unrealizedPnlUsd = Objects.requireNonNull(
                unrealizedPnlUsd,
                "unrealizedPnlUsd is required"
        );
        Objects.requireNonNull(explanation, "explanation is required");
    }

    public static PositionEvaluation missingQuotes() {
        return new PositionEvaluation(
                PositionAction.HOLD,
                PositionDecisionReason.MISSING_QUOTES,
                Optional.empty(),
                Optional.empty(),
                "Position cannot be evaluated because one or both leg quotes are missing"
        );
    }
}
