# Tested strategies

Explore the tested ERN and WealthyOption strategies, their reproducible requests, and the results obtained under consistent historical backtesting assumptions.

## Research folders

| Directory | Purpose |
| --- | --- |
| [`strategies-theory/`](strategies-theory/) | Explains how each strategy works and documents its implemented rules, assumptions and limitations. |
| [`strategies-postmortem/`](strategies-postmortem/) | Compares repository results with estimates published by the official ERN and WealthyOption websites. |
| [`examples/`](examples/) | Contains the versioned JSON request bodies used to reproduce each tested scenario. |
| [`results/`](results/) | Contains the complete JSON response for each backtest and human-readable annual and monthly performance tables. |


## Tested scenarios

| Strategy | Underlying | Capital | Variant | Request | Full result |
| --- | --- | ---: | --- | --- | --- |
| WealthyOption puts replication | SPXW | USD 1,000,000 | Three put sleeves | [Request](examples/wealthy-option/spxw-puts-large-capital.json) | [Result](results/wealthy-option/spxw-puts-large-capital.json) |
| WealthyOption calls replication | SPXW | USD 1,000,000 | Three call sleeves | [Request](examples/wealthy-option/spxw-calls-large-capital.json) | [Result](results/wealthy-option/spxw-calls-large-capital.json) |
| WealthyOption puts and calls replication | SPXW | USD 1,000,000 | Three put plus three call sleeves | [Request](examples/wealthy-option/spxw-puts-and-calls-large-capital.json) | [Result](results/wealthy-option/spxw-puts-and-calls-large-capital.json) |
| WealthyOption puts replication | SPY | USD 50,000 | Three put sleeves | [Request](examples/wealthy-option/spy-puts-50k.json) | [Result](results/wealthy-option/spy-puts-50k.json) |
| WealthyOption puts and calls replication | SPY | USD 50,000 | Three put plus three call sleeves | [Request](examples/wealthy-option/spy-puts-and-calls-50k.json) | [Result](results/wealthy-option/spy-puts-and-calls-50k.json) |
| WealthyOption puts replication | XSP | USD 50,000 | Three put sleeves | [Request](examples/wealthy-option/xsp-puts-50k.json) | [Result](results/wealthy-option/xsp-puts-50k.json) |
| ERN puts only | SPXW | USD 1,000,000 | 0DTE and 1DTE | [Request](examples/ern/puts-spxw-large-both.json) | [Result](results/ern/puts-spxw-large-both.json) |
| ERN puts only | SPXW | USD 1,000,000 | 1DTE only | [Request](examples/ern/puts-spxw-large-one-dte.json) | [Result](results/ern/puts-spxw-large-one-dte.json) |
| ERN puts only | SPXW | USD 1,000,000 | 0DTE only | [Request](examples/ern/puts-spxw-large-zero-dte.json) | [Result](results/ern/puts-spxw-large-zero-dte.json) |
| ERN defined-risk put spread | SPXW | USD 50,000 | 1DTE, 50 points | [Request](examples/ern/spreads-spxw-50k.json) | [Result](results/ern/spreads-spxw-50k.json) |
| ERN defined-risk put spread | SPXW | USD 1,000,000 | 1DTE, 50 points | [Request](examples/ern/spreads-spxw-large.json) | [Result](results/ern/spreads-spxw-large.json) |

The original eight results were executed sequentially. The SPXW calls-only,
SPXW combined and SPY combined results were then executed sequentially on
`2026-08-16`. All eleven use the engine-wide non-positive-ask guard; none
depends on a separate strategy-specific execution branch.

The SPY combined response was generated from code commit `848ed8a` after the
SPY call import completed. Its request fixes the execution assumptions, and its
response records coverage, diagnostics and warnings alongside the full trade
log and equity curve.

The three published WO responses predate the explicit strategy names and
therefore retain `WEALTHY_OPTION_REPLICATION` as returned provenance. In every
case that legacy value means the three-put-only implementation; new requests
must use `WEALTHY_OPTION_PUTS_REPLICATION`.

### Reduced-capital scenarios

The USD 50,000 scenarios ask whether the strategy can be represented with
smaller, whole option positions. They are feasibility tests, not recommended
account sizes and not proportional copies of the large-capital results.

- WO tests both SPY and XSP. Their smaller notionals make independently sized
  sleeves possible. SPY supports both the three-put and six-sleeve modeled
  allocations with USD 50,000 and produced materially better availability and
  performance than XSP in the stored dataset. SPY options are American-style
  and physically settled, so this does not establish that every live USD
  50,000 account can fund or survive either configuration.
- ERN uses a defined-risk SPXW spread because an uncovered SPXW put is too
  coarse for the intended comparison. The protective put bounds modeled loss
  but consumes credit and sharply reduces the number of qualifying entries.

These tests solve the sizing problem differently: WO changes the instrument,
whereas ERN changes the payoff. Their results should not be treated as a
head-to-head comparison of the same small-account implementation.

Real broker margin, buying-power changes and forced liquidation are outside
the model. `initialCapital: 50000` should therefore be read as a research input,
not as a statement that the strategy is suitable or fundable in every live
USD 50,000 account.

The ERN requests declare their option tick size explicitly. The 0DTE examples
enable their safety filter and use a USD 0.20 target with a USD 0.15 hard
minimum credit. The 1DTE examples preserve legacy premium-first selection by
leaving their safety filter disabled.

All six WO requests allow at most `0.02` absolute delta deviation and a `0.50`
relative bid/ask spread. They use `ASK_OR_LIQUID_60_PERCENT`, so a profit target
can be supported either by a directly marketable ask or by the documented
inside-spread inference on a sufficiently liquid quote. Calls use their
published 65%-of-spread model despite the legacy fill-mode enum name and
additionally allow the documented USD 0.10 absolute-spread exception for
low-premium profit-target observations.

## Result comparison

| Model | Underlying | Ending capital | Total return | Annualized | Max drawdown | Calmar ratio | Trades | Win rate | Profit factor |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| WO replication | SPXW | USD 3,497,382.61 | 249.74% | 13.97% | 22.90% | 0.610 | 8,367 | 97.32% | 1.498 |
| WO calls replication | SPXW | USD 1,360,674.05 | 36.07% | 3.27% | 8.18% | 0.400 | 6,071 | 98.39% | 1.839 |
| WO puts and calls replication | SPXW | USD 4,711,424.12 | 371.14% | 17.58% | 21.43% | 0.820 | 14,438 | 97.77% | 1.508 |
| WO replication | SPY | USD 150,642.13 | 201.28% | 12.21% | 21.10% | 0.579 | 7,400 | 97.26% | 1.526 |
| WO puts and calls replication | SPY | USD 189,138.72 | 278.28% | 14.91% | 23.64% | 0.631 | 12,221 | 97.75% | 1.548 |
| WO replication | XSP | USD 84,091.32 | 68.18% | 5.58% | 31.16% | 0.179 | 6,696 | 96.85% | 1.248 |
| ERN puts, both sleeves | SPXW | USD 1,158,493 | 15.85% | 1.55% | 1.81% | 0.856 | 3,198 | 97.50% | 2.370 |
| ERN puts, 1DTE only | SPXW | USD 1,131,151 | 13.12% | 1.30% | 1.80% | 0.720 | 1,885 | 97.93% | 2.807 |
| ERN puts, 0DTE only | SPXW | USD 1,012,410 | 1.24% | 0.13% | 1.19% | 0.109 | 1,388 | 96.69% | 1.226 |
| ERN put spread | SPXW | USD 1,016,260 | 1.63% | 0.17% | 1.70% | 0.099 | 188 | 98.40% | 1.887 |
| ERN put spread | SPXW | USD 50,813 | 1.63% | 0.17% | 1.70% | 0.099 | 188 | 98.40% | 1.887 |

All eleven published results use the engine-wide non-positive-ask guard: a
position cannot be closed or marked from a missing or non-positive short-leg
ask. The five ERN responses were regenerated after the rule became common to
the engine.

The ERN tests performed with XSP did not obtain a positive annualized return,
so XSP is not retained as a tested ERN scenario in this repository.

## What stands out

- The WO replications produced the highest return and also the largest
  drawdowns. Their high win rate does not show the size of expiration losses;
  inspect the complete result files in the tested-scenarios table above and the
  [WO postmortem](strategies-postmortem/wealthy-option.md).
- Calls alone produced much lower return and drawdown than puts. Combining all
  six sleeves raised annualized return from 13.97% to 17.58% while reducing
  maximum drawdown from 22.90% to 21.43% in this modeled period. This does not
  establish live margin feasibility: the combined configuration represents
  160% gross modeled allocation and relies on portfolio-margin offset.
- SPY makes both the modeled three-sleeve and six-sleeve WO configurations
  mechanically viable at USD 50,000. Adding calls raised CAGR from 12.21% to
  14.91%, but also raised maximum drawdown from 21.10% to 23.64%. This is
  modeled feasibility, not a live minimum-capital recommendation.
- The [ERN postmortem](strategies-postmortem/early-retirement-now.md) separates the modern
  0DTE/1DTE approximation from ERN's older formal backtests and from the
  project-specific defined-risk spread adaptation.
- The ERN 1DTE sleeve generated most of the combined ERN result. Adding the
  0DTE sleeve increased total return from 13.12% to 15.85% while leaving maximum
  drawdown close to 1.8%.
- The standalone ERN 0DTE sleeve produced 1.24% total return. Its USD 5,039 in
  commissions is material relative to USD 12,410 net P&L.
- The SPXW spread found 188 trades with a 98.40% win rate. That sample must not
  be read as evidence that losses are immaterial in other periods or execution
  conditions.
- The ERN tests on XSP did not produce positive annualized returns, so the
  repository retains only SPXW ERN scenarios.
