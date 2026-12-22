// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public record StrategyEvaluation(
        Optional<TradeProposal> proposal,
        List<String> reasons
) {
    public StrategyEvaluation {
        proposal = Objects.requireNonNull(proposal, "proposal is required");
        reasons = List.copyOf(Objects.requireNonNull(reasons, "reasons are required"));
    }

    public static StrategyEvaluation skipped(String reason) {
        return new StrategyEvaluation(Optional.empty(), List.of(reason));
    }

    public static StrategyEvaluation proposed(TradeProposal proposal) {
        return new StrategyEvaluation(Optional.of(proposal), List.of());
    }
}
