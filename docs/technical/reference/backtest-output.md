# Historical backtest output

`POST /api/v1/backtests/historical` returns dataset diagnostics, effective
strategy parameters and a nested `report`.

## Dataset diagnostics

| Field | Meaning |
| --- | --- |
| `underlying`, `strategy` | Effective root and strategy. |
| `requestedStartDate`, `requestedEndDate` | Requested inclusive interval. |
| `tradingDays` | Distinct trading dates processed. |
| `marketFrames` | Five-minute market snapshots sent to the engine. |
| `optionQuoteRows` | Option observations included in those frames. |
| `marketDataSource` | Current value is `THETADATA_5M`. |
| `invalidUnderlyingQuoteRows` | Rows detected with missing or non-positive underlying price. A complete 09:30 frame can be retained as exit-only using the last valid underlying from the immediately prior Cboe session; other invalid rows are excluded. |
| `zeroDteQuoteRows` | Same-day-expiration observations available for tracking and entry. |
| `estimatedExpirationTrades` | Trades settled with an estimated expiration observation. |
| `shortCandidateDays` | Dataset coverage diagnostic for short-option candidates. |
| `woMaximumDeltaDeviation`, `woMaximumRelativeSpread` | Effective WO entry-quality limits; omitted for ERN modes. |
| `woProfitTargetFillMode` | Effective WO profit-target execution mode: `ASK_ONLY` or `ASK_OR_LIQUID_60_PERCENT`. |
| `woPositionMode` | Effective WO sleeve selection: `PUTS_ONLY`, `CALLS_ONLY` or `PUTS_AND_CALLS`. |
| `woCallMaximumAbsoluteProfitTargetSpread` | Fixed USD `0.10` alternative liquidity limit for inferred call profit-target fills; omitted when calls are not selected. |
| `woDeltaRejectedEntryFrames` | WO sleeve/frame entry evaluations rejected by the delta-distance limit. A frame can also appear in the spread count. |
| `woSpreadRejectedEntryFrames` | WO sleeve/frame entry evaluations rejected by the relative-spread limit. |
| `woSpreadRejectedProfitTargetFrames` | Would-be inferred WO profit-target observations withheld because their relative spread exceeded the limit and the ask itself remained above the GTC limit. |
| `woAskOnlyRejectedInferredProfitTargetFrames` | Inside-spread observations that would satisfy the sleeve spread model (60% puts; 65% calls) but were withheld because `ASK_ONLY` was selected. |
| `woExitOnlyRejectedProfitTargetFrames` | Would-be WO profit-target observations withheld because a recovered 09:30 `EXIT_ONLY` frame cannot prove execution. |
| `woDirectAskProfitTargetFills` | WO profit-target closes supported by an observed ask at or below the GTC limit. |
| `woInferredProfitTargetFills` | WO profit-target closes inferred inside the spread; always zero under `ASK_ONLY`. |
| `woCallAbsoluteSpreadQualifiedProfitTargetFills` | Inferred call exits accepted by the USD 0.10 absolute-spread alternative after failing the relative-spread guard. |
| `capitalRequirementModel` | Sizing/risk model used by the selected strategy. |

The response then echoes effective WO, risk and ERN parameters after defaults
have been applied. Fields irrelevant to the chosen strategy are omitted because
JSON is configured to exclude null values.

Frames follow the persisted Cboe regular-session calendar. Normal sessions use
09:30-16:00 New York time and half days use 09:30-13:00. Holidays, exceptional
full closures and observations after the modeled close are not sent to the
engine.

The backtest requires continuous persisted coverage from seven days before the
request through seven days after it. This supports previous-session validation
and expirations near the final requested date. Missing dates abort the request;
the Java ruleset is not used as a runtime fallback.
The modeled cutoff excludes Global Trading Hours, curb trading and later
activity that may exist for non-expiring Cboe option series.

## Report metrics

| Field | Meaning |
| --- | --- |
| `startedAt`, `endedAt` | First and last processed market timestamps, not wall-clock runtime. |
| `initialCapital`, `endingCapital` | Starting and final realized account equity. |
| `netPnl` | Ending capital minus initial capital after modeled costs. |
| `totalReturnPercent` | Net P&L divided by initial capital. |
| `annualizedReturnPercent` | Compounded annualization across the simulated time interval. |
| `maximumDrawdownPercent` | Largest peak-to-trough decline using marked operation equity. |
| `trades` | Closed operations; a two-leg spread is one trade. |
| `winners`, `losers` | Trades with positive or negative net P&L. Zero-P&L trades are neither. |
| `winRatePercent` | Winners divided by closed trades. |
| `profitFactor` | Gross winning net P&L divided by absolute gross losing net P&L; omitted when undefined. |
| `totalCommissions` | Sum of modeled commissions. |
| `totalSlippage` | Sum of explicit request slippage, excluding strategy-specific NBBO spread models. |
| `warnings` | Data, execution and methodology qualifications for this exact run. |

Annualizing a short interval can be highly misleading. Compare results only
after checking that dates, data coverage, costs and assumptions match.

## Trade log

Each `tradeLog` entry contains:

| Field | Meaning |
| --- | --- |
| `strategyId` | Sleeve or strategy component responsible for the operation. |
| `openedAt`, `closedAt` | UTC timestamps. |
| `shortContract`, `longContract` | Contract records; the long contract is absent for naked puts. |
| `quantity` | Number of contracts or vertical spreads. |
| `entryCreditPerSpread` | Per-unit entry credit in option points. |
| `exitDebitPerSpread` | Per-unit closing debit in option points. |
| `grossPnl` | P&L before commissions and explicit slippage. |
| `commissions`, `slippage`, `netPnl` | Modeled costs and final trade P&L. |
| `exitReason` | Why the operation closed. |

A contract record contains `symbol`, `tradingClass`, `expiration`, `strike`,
`type` and `multiplier`.

Possible exit reasons are:

- `PROFIT_TARGET`
- `STOP_LOSS`
- `ROLL_TRIGGER`
- `EXPIRATION_WINDOW`
- `EXPIRATION`
- `ESTIMATED_EXPIRATION`
- `END_OF_DATA`

Not every current strategy uses every reason.

## Equity curve

The curve starts with initial capital and adds one point per completed
operation. Each point contains:

- `timestamp`: realization timestamp;
- `equity`: realized equity after that operation;
- `lowestEquityDuringOperation`: lowest marked account equity while it was open;
- `lowestEquityTimestamp`: when that low was observed.

The additional low fields let maximum drawdown reflect adverse movement while
a trade was open instead of using only closing values. They are based on
five-minute observations and therefore cannot see intraframe lows.

A missing or non-positive ask on the short leg is not executable close
evidence. The engine treats that position quote as unavailable for WO, ERN
puts and ERN spreads; a `bid=0, ask>0` quote remains usable because the ask is
the side required to buy back the short option.

## Warnings and reproducibility

Never strip `warnings` from a published result. They disclose items such as:

- five-minute fill limitations;
- prior-close VIX treatment;
- estimated expiration settlements;
- modeled margin and stop behavior;
- strategy components deliberately excluded;
- use of SPY or XSP as a smaller-instrument alternative and the associated
  product-model differences.

For publication, keep the exact request JSON, complete summary JSON, dataset
coverage, configuration and execution assumptions together. Published
responses are linked from
[Tested strategies](../../research/README.md).


---

📡 free trading signals — daily picks → [https://194-242-56-10.sslip.io/m/gh](https://194-242-56-10.sslip.io/m/gh)
