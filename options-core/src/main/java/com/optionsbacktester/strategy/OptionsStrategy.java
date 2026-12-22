// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.strategy;

import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.PortfolioSnapshot;
import com.optionsbacktester.domain.PositionEvaluation;
import com.optionsbacktester.domain.StrategyEvaluation;
import com.optionsbacktester.domain.TradeProposal;

public interface OptionsStrategy {
    StrategyEvaluation evaluate(MarketSnapshot market, PortfolioSnapshot portfolio);

    default PositionEvaluation evaluateOpenPosition(
            TradeProposal position,
            MarketSnapshot market
    ) {
        return PositionEvaluation.missingQuotes();
    }
}
