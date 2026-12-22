// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.strategy;

import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.ExpirationSchedule;
import com.optionsbacktester.domain.TradeProposal;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

/**
 * Optional execution details used by the historical engine.
 *
 * <p>It exists for research modes whose published rules include timing,
 * overlapping positions, or broker-specific commission behaviour.</p>
 */
public interface BacktestExecutionRules {

    default Duration minimumReentryDelay() {
        return Duration.ZERO;
    }

    default boolean canOpenAdditionalPosition(
            List<TradeProposal> openPositions,
            MarketSnapshot market
    ) {
        return false;
    }

    default boolean canOpenAdditionalPosition(
            List<TradeProposal> openPositions,
            MarketSnapshot market,
            ExpirationSchedule expirationSchedule
    ) {
        return canOpenAdditionalPosition(openPositions, market);
    }

    default boolean waiveExitCommission(BigDecimal closeDebitPerContract) {
        return false;
    }
}
