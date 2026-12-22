// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record TradeProposal(
        String strategyId,
        Instant timestamp,
        List<TradeLeg> legs,
        int quantity,
        BigDecimal creditPerSpread,
        BigDecimal maximumLossUsd,
        BigDecimal targetProfitUsd,
        String explanation
) {
    public TradeProposal {
        Objects.requireNonNull(strategyId, "strategyId is required");
        Objects.requireNonNull(timestamp, "timestamp is required");
        legs = List.copyOf(Objects.requireNonNull(legs, "legs are required"));
        Objects.requireNonNull(creditPerSpread, "creditPerSpread is required");
        Objects.requireNonNull(maximumLossUsd, "maximumLossUsd is required");
        Objects.requireNonNull(targetProfitUsd, "targetProfitUsd is required");
        Objects.requireNonNull(explanation, "explanation is required");
        if (legs.isEmpty() || legs.size() > 2 || quantity <= 0) {
            throw new IllegalArgumentException(
                    "a proposal requires one or two legs and positive quantity"
            );
        }
        long sellLegs = legs.stream()
                .filter(leg -> leg.action() == OrderAction.SELL)
                .count();
        long buyLegs = legs.stream()
                .filter(leg -> leg.action() == OrderAction.BUY)
                .count();
        if (sellLegs != 1 || (legs.size() == 1 && buyLegs != 0)
                || (legs.size() == 2 && buyLegs != 1)) {
            throw new IllegalArgumentException(
                    "a proposal requires one short leg and at most one protective long leg"
            );
        }
    }
}
