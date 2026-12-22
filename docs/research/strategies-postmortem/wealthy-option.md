# WealthyOption (WO) postmortem

This postmortem evaluates how faithfully the `WEALTHY_OPTION_*_REPLICATION`
family reproduces the publicly described WealthyOption strategy and explains the
differences found while validating it against historical data. It compares
methodology first and performance second: two backtests with different data,
sampling and fill evidence cannot be expected to produce identical trades.

## Executive conclusion

The published local results are a **rule-level replication of WO's three
naked-put sleeves**, but they are **not an exact trade-for-trade replica**. The
engine also implements WO's three call sleeves and can run either side or all
six; every mode has a complete local result artifact.

The implementation matches the published put and call deltas, profit targets,
allocations, side-specific spread fills and call entry cutoff, plus expiration
choice, no-0DTE rule, GTC exits, expiration treatment, re-entry and the 20%
adverse-move sizing model. The principal uncertainty is
execution: the local data is observed every five minutes, whereas the official
Whispertrades backtester evaluates at ten-second intervals. The repository must
therefore decide whether a GTC limit would have filled between observations.

| SPXW mode | Local CAGR / maximum drawdown | Official CAGR / maximum drawdown | Interpretation |
| --- | ---: | ---: | --- |
| Three puts | 13.97% / 22.90% | 19.0% / 21.2% | The broad payoff pattern is reproduced, but local performance is weaker. |
| Three calls | 3.27% / 8.18% | 3.9% / 5.6% | Trade count and win rate are close, but local drawdown and fees are higher. |
| Three puts and three calls | 17.58% / 21.43% | 23.1% / 19.2% | Calls improve the local return-to-drawdown ratio, subject to modeled margin and fill assumptions. |

After correcting data-quality and execution defects, every local SPXW mode
remained profitable and retained WO's expected pattern of many small winners
and rare large losses. Differences in period, data and execution prevent a
trade-for-trade comparison. The combined result also assumes 160% gross modeled
allocation and does not prove that a live account would receive or retain the
required Portfolio Margin offset.

## Evidence and inputs

The published local requests cover `2017-01-01` through `2026-08-01`; usable
observations run from `2017-01-03` through `2026-07-31`. All six results use
ThetaData NBBO and first-order Greeks at five-minute intervals, the persisted
Cboe session calendar and the WO data-quality controls described below.
The three puts-only responses retain `WEALTHY_OPTION_REPLICATION`, the legacy
name of what is now explicitly called `WEALTHY_OPTION_PUTS_REPLICATION`; those
artifacts remain unchanged so their returned metadata is not rewritten after
execution. The three newer responses contain their explicit strategy names
and position modes.

| Scenario | Request | Complete response |
| --- | --- | --- |
| SPXW, USD 1,000,000 | [Request](../examples/wealthy-option/spxw-puts-large-capital.json) | [Result](../results/wealthy-option/spxw-puts-large-capital.json) |
| SPXW calls, USD 1,000,000 | [Request](../examples/wealthy-option/spxw-calls-large-capital.json) | [Result](../results/wealthy-option/spxw-calls-large-capital.json) |
| SPXW puts and calls, USD 1,000,000 | [Request](../examples/wealthy-option/spxw-puts-and-calls-large-capital.json) | [Result](../results/wealthy-option/spxw-puts-and-calls-large-capital.json) |
| SPY, USD 50,000 | [Request](../examples/wealthy-option/spy-puts-50k.json) | [Result](../results/wealthy-option/spy-puts-50k.json) |
| SPY puts and calls, USD 50,000 | [Request](../examples/wealthy-option/spy-puts-and-calls-50k.json) | [Result](../results/wealthy-option/spy-puts-and-calls-50k.json) |
| XSP, USD 50,000 | [Request](../examples/wealthy-option/xsp-puts-50k.json) | [Result](../results/wealthy-option/xsp-puts-50k.json) |

The original three puts-only runs share the same documented execution
assumptions. SPXW calls-only, SPXW combined and SPY combined were executed
sequentially on `2026-08-16`, including the explicit modes and call-liquidity
behavior. They were not generated from separate WO branches.
The result warnings record data coverage, invalid rows, estimated settlements
and execution assumptions. The implementation itself is specified in [WO
strategy theory](../strategies-theory/wealthy-option.md).

## What the official strategy publishes

The [WealthyOption strategy page](https://wealthyoption.com/) describes
continuous short SPX positions using the nearest 1-4 DTE expiration, no new
0DTE entries, delta-based strikes, GTC profit targets and losses held to
expiration. Its three-put allocation is:

| Sleeve | Absolute delta | Profit target | Portfolio allocation |
| --- | ---: | ---: | ---: |
| Put 1 | 0.055 | 74% | 25% |
| Put 2 | 0.065 | 72% | 30% |
| Put 3 | 0.075 | 69% | 25% |

The site's put-only summary reports:

| Trades | CAGR | Maximum drawdown | MAR |
| ---: | ---: | ---: | ---: |
| 5,271 | 22.6% | 17.9% | 1.26 |

That table is explicitly presented as rudimentary and appears to be an older
summary. The currently linked [put-only
backtest](https://whispertrades.com/backtests/2G1EVHX1AK/view) is used as the
primary comparison because it provides a period and complete statistics:

| Metric | Official put-only | Official calls-only | Official puts and calls |
| --- | ---: | ---: | ---: |
| Period | 2016-09-01 to 2025-12-05 | 2016-09-01 to 2025-12-05 | 2016-09-01 to 2026-04-17 |
| Initial capital | USD 500,000 | USD 500,000 | USD 1,000,000 |
| Ending capital | USD 2,503,717 | USD 709,384 | USD 7,428,163 |
| Total return | 400.7% | 41.9% | 642.8% |
| CAGR | 19.0% | 3.9% | 23.1% |
| Maximum drawdown | 21.2% | 5.6% | 19.2% |
| CAGR / maximum drawdown (MAR) | 0.90 | 0.70 | 1.21 |
| Trades | 8,251 | 6,144 | 15,021 |
| Win rate | 97.5% | 98.4% | 97.8% |
| Profit factor | 1.63 | 2.03 | 1.63 |
| Total fees | USD 77,374 | USD 17,468 | USD 309,009 |

WO currently describes its actual portfolio as six independent sleeves: three
puts and three calls, with most available cash separately invested in VGSH. The
linked [calls-only backtest](https://whispertrades.com/backtests/PI2IKGAZDH/view)
and [six-position options backtest](https://whispertrades.com/backtests/KYEZCPXGSN/view)
provide the corresponding side-specific and combined benchmarks. The puts-only
and calls-only backtests share a period and initial capital. The combined
backtest begins on the same date but uses USD 1,000,000 and extends through
2026-04-17, so its results are not an additive attribution of the two
side-specific columns. VGSH is not listed as a position in the linked
six-position backtest and should not be assumed to contribute to its reported
return.


Official sources were reviewed on `2026-08-16`.

## Rule-by-rule fidelity

| Area | Fidelity | Assessment |
| --- | --- | --- |
| Put sleeves | High | The three deltas, profit targets and 25/30/25 allocations match the published configuration. |
| Call sleeves | High at published-rule level | The 2/2.5/3 deltas, 78/80/83% targets, 25/30/25 allocations, 65%-spread fills and strict pre-15:00 entry cutoff match the published six-position configuration. Calls run independently and do not use the put expiration-overlap rule. The absolute-spread exit safeguard remains a local approximation. |
| Expiration selection | High | The nearest available 1-4 calendar DTE expiration is selected before the strike; new 0DTE entries are forbidden. |
| Position lifecycle | High | Each sleeve is independent, remains continuously invested when possible, uses a GTC profit target and holds losers to expiration without a stop or roll. |
| Position sizing | High conceptually | Risk is `short strike * 20% * 100`, as published by WO. Whole-contract rounding and limited account size make realized exposure discontinuous. Broker margin calls and forced liquidation are not modeled. |
| Entry price | Close approximation | Puts use 60% and calls use 65% of the observed spread. The local engine applies the side-specific percentage to the five-minute quote selected after 09:34. |
| Profit-target fill | Moderate | The official engine can inspect ten-second observations. The local result uses `ASK_OR_LIQUID_60_PERCENT`: direct fills when ask reaches the limit, otherwise an inferred side-specific 60%/65%-of-spread fill on a quote that passes its liquidity safeguard. |
| Re-entry delay | Moderate | WO specifies one minute. With five-minute data, the local engine must wait for the next frame, normally making the delay one to five minutes. |
| Expiration overlap | Close approximation | The repository permits a replacement during the final ten minutes while an expiring position remains open, corresponding to WO's documented 0DTE doubling near 15:50. |
| Sessions and settlement | Conservative approximation | A persisted Cboe calendar controls regular days, half days and closures. The modeled 16:00/13:00 cutoff is not a claim that every SPX series has identical settlement mechanics. |
| Portfolio | Locally tested | The engine can run three puts, three calls or all six and publishes each SPXW variant plus SPY puts-only and combined. The combined results assume the intended cross-side Portfolio Margin offset; VGSH/idle-cash yield, actual margin expansion, liquidation and tail hedges are excluded. |
| SPY | Small-account feasibility test | The smaller notional lets all six sleeves trade with USD 50,000, but American exercise, physical delivery and live broker funding are not modeled. |
| XSP | Portability test | WO trades SPX. The official site lists XSP as an alternative but warns that size, liquidity, strikes and fees differ. XSP is not evidence of exact SPX replication. |

The delta and spread guards are not published WO entry rules. They are
data-quality safeguards: the official backtesting platform also states that it
filters extreme deltas and wide spreads, but its exact thresholds are not
public. The local thresholds therefore align with the intent, not necessarily
with the official implementation.

The first local calls-only comparison rejected many otherwise plausible
low-premium profit-target observations because a one- or two-tick SPXW call
market can exceed 50% relative spread. The current implementation therefore
allows inferred call exits through either the relative guard or an absolute
USD 0.10 spread, while leaving entry relative-only. The published calls result
records 2,932 direct-ask profit targets and 2,518 inferred targets. Of the
inferred targets, 2,289 qualified through the USD 0.10 absolute alternative.
The exception is therefore material rather than a rare cleanup case and should
be retained as an explicit sensitivity assumption.

## Final observed results

| Metric | Official put-only backtest | Local SPXW | Local SPY | Local XSP |
| --- | ---: | ---: | ---: | ---: |
| Strategy scope | Three puts | Three puts | Three puts | Three puts |
| Period | 2016-09-01 to 2025-12-05 | 2017-01-03 to 2026-07-31 | 2017-01-03 to 2026-07-31 | 2017-01-03 to 2026-07-31 |
| Initial capital | USD 500,000 | USD 1,000,000 | USD 50,000 | USD 50,000 |
| Ending capital | USD 2,503,717 | USD 3,497,382.61 | USD 150,642.13 | USD 84,091.32 |
| CAGR | 19.0% | 13.97% | 12.21% | 5.58% |
| Maximum drawdown | 21.2% | 22.90% | 21.10% | 31.16% |
| CAGR / maximum drawdown | 0.90 | 0.610 | 0.579 | 0.179 |
| Trades | 8,251 | 8,367 | 7,400 | 6,696 |
| Win rate | 97.5% | 97.32% | 97.26% | 96.85% |
| Profit factor | 1.63 | 1.498 | 1.526 | 1.248 |
| Fees / commissions | USD 77,374 | USD 117,723 | USD 34,963 | USD 20,499 |

### Calls-only and combined SPXW

| Metric | Official calls-only | Local calls-only |
| --- | ---: | ---: |
| Period | 2016-09-01 to 2025-12-05 | 2017-01-03 to 2026-07-31 |
| Initial capital | USD 500,000 | USD 1,000,000 |
| Ending capital | USD 709,384 | USD 1,360,674.05 |
| Total return | 41.9% | 36.07% |
| CAGR | 3.9% | 3.27% |
| Maximum drawdown | 5.6% | 8.18% |
| CAGR / maximum drawdown | 0.70 | 0.400 |
| Trades | 6,144 | 6,071 |
| Win rate | 98.4% | 98.39% |
| Profit factor | 2.03 | 1.839 |
| Fees / commissions | USD 17,468 | USD 42,056 |

The calls-only trade count and win rate are unusually close despite the
non-equivalent periods. Return, profit factor and drawdown remain weaker
locally, so the similarity is evidence that the broad payoff pattern was
reproduced, not evidence of trade-for-trade identity.

| Metric | Official puts and calls | Local puts and calls |
| --- | ---: | ---: |
| Period | 2016-09-01 to 2026-04-17 | 2017-01-03 to 2026-07-31 |
| Initial capital | USD 1,000,000 | USD 1,000,000 |
| Ending capital | USD 7,428,163 | USD 4,711,424.12 |
| Total return | 642.8% | 371.14% |
| CAGR | 23.1% | 17.58% |
| Maximum drawdown | 19.2% | 21.43% |
| CAGR / maximum drawdown | 1.21 | 0.820 |
| Trades | 15,021 | 14,438 |
| Win rate | 97.8% | 97.77% |
| Profit factor | 1.63 | 1.508 |
| Fees / commissions | USD 309,009 | USD 234,060 |

The local combined result produced 5.52 percentage points less CAGR and 2.23
points more maximum drawdown than the official six-position backtest. Trade
count and win rate were close, but that does not remove the period, data and
execution differences.

| Local SPXW scope | Ending capital | CAGR | Max drawdown | Calmar | Trades |
| --- | ---: | ---: | ---: | ---: | ---: |
| Three puts | USD 3,497,382.61 | 13.97% | 22.90% | 0.610 | 8,367 |
| Three calls | USD 1,360,674.05 | 3.27% | 8.18% | 0.400 | 6,071 |
| Three puts plus three calls | USD 4,711,424.12 | 17.58% | 21.43% | 0.820 | 14,438 |

The combined result is not the arithmetic sum of two fixed-dollar P&L series.
Each sleeve sizes whole contracts from the shared evolving equity, so gains and
losses on one side change later quantities on both sides. In this period calls
raised CAGR by 3.61 percentage points and lowered maximum drawdown by 1.47
points relative to puts-only, improving Calmar from 0.610 to 0.820.

### SPY puts-only versus puts and calls

| Local SPY scope | Ending capital | Total return | CAGR | Max drawdown | Calmar | Trades | Profit factor | Fees |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Three puts | USD 150,642.13 | 201.28% | 12.21% | 21.10% | 0.579 | 7,400 | 1.526 | USD 34,963 |
| Three puts plus three calls | USD 189,138.72 | 278.28% | 14.91% | 23.64% | 0.631 | 12,221 | 1.548 | USD 57,066 |

Adding calls to SPY raised CAGR by 2.70 percentage points and maximum drawdown
by 2.54 points. Calmar improved only modestly, from 0.579 to 0.631. This is not
an isolated fixed-dollar calls contribution: all six sleeves resize whole
contracts from the same evolving account equity, and their modeled 160% gross
allocation relies on a Portfolio Margin offset that the engine does not
independently validate. The combined response contains all 7,400 put closures
from the puts-only run plus 4,821 call closures; the lower call count than the
SPXW calls-only test reflects SPY's distinct chain, whole-contract sizing and
quote eligibility rather than a missing strategy side.

#### Small-account conclusion: prefer SPY puts-only

For a conservative USD 50,000 implementation, the local evidence does not make
the combined SPY mode compelling enough to justify its additional risk and
complexity. It is important to state the trade-off accurately: combined SPY
has the higher terminal return and its Calmar is slightly higher, so puts-only
is not the mathematical winner on every reported metric. It is the preferred
small-account variant when robustness, capital demands and execution
uncertainty are weighted more heavily than maximizing backtested return.

- The extra three call sleeves increased CAGR by 2.70 percentage points, but
  maximum drawdown also increased by 2.54 points. Calmar improved by only
  `0.052`, from `0.579` to `0.631`.
- Trades increased by 65.1%, from 7,400 to 12,221, and modeled commissions
  increased by 63.2%, from USD 34,963 to USD 57,066. That is substantially more
  execution for a modest improvement in risk-adjusted return.
- Puts-only represents 80% modeled allocation. Combining both sides represents
  160% gross modeled allocation and relies on cross-side Portfolio Margin
  offset. The engine does not prove that a USD 50,000 live account would receive
  or retain that buying-power treatment through stress.
- SPY options are American-style and physically settled. Both modes omit early
  assignment and stock delivery, but short calls add dividend-related early
  assignment, short-stock and theoretically unbounded upside exposure that the
  historical result does not simulate operationally.
- The combined result relies on the call-specific low-premium liquidity
  approximation: 1,950 profit-target fills qualified through the USD 0.10
  absolute-spread alternative. Puts-only avoids this additional source of model
  sensitivity.
- Whole-contract sizing is coarse at USD 50,000. Adding three independent
  sleeves makes exposure and margin change in larger discrete steps relative
  to account equity, while the backtest omits broker liquidation.

Among the tested reduced-capital choices, SPY puts-only therefore offers the
clearest conservative compromise. It materially outperformed XSP puts-only
(`12.21%` versus `5.58%` CAGR, `21.10%` versus `31.16%` drawdown) without the
combined SPY mode's 160% gross allocation and call-execution assumptions. This
is a conclusion about the repository's tested models, not a recommendation
that naked SPY puts are suitable or fundable in every USD 50,000 live account.

Local SPXW produced 5.03 percentage points less CAGR and 1.70 percentage points
more maximum drawdown than the official put-only backtest. Its risk-adjusted
return ratio was 0.610 versus 0.90. The similar trade totals do not imply
trade-for-trade equivalence because the intervals, data sources and execution
models differ.

SPY retained a risk-and-return profile close to SPXW while allowing each sleeve
to hold whole contracts from USD 50,000. It therefore makes both the modeled
three-put and combined six-sleeve configurations mechanically viable at
smaller capital. This is a backtest sizing result, not evidence that USD 50,000
is sufficient under a live broker's margin and assignment rules.

The yearly series also shows why a terminal return is insufficient. SPXW made
44.29% in 2020 while suffering a 22.83% intra-year drawdown; it lost 0.87% in
2022 and 0.24% in 2024. The result depends strongly on the path and timing of a
small number of expiration losses.

## The payoff pattern was reproduced

The final results strongly reproduce WO's defining distribution: a very high
win rate does not imply low risk because occasional expiration losses are much
larger than normal winners.

| Diagnostic | SPXW | SPY | XSP |
| --- | ---: | ---: | ---: |
| Average winning trade | USD 922.11 | USD 40.59 | USD 26.48 |
| Average losing trade | -USD 22,372.28 | -USD 943.30 | -USD 652.38 |
| Profit-target trades | 8,070 | 7,052 | 6,406 |
| Net P&L from profit targets | USD 7,434,019.61 | USD 285,336.53 | USD 169,466.12 |
| Regular expiration trades | 291 | 342 | 281 |
| Net P&L from regular expirations | -USD 4,939,768.00 | -USD 184,829.20 | -USD 135,028.80 |

All three SPXW sleeves were profitable: the 5.5, 6.5 and 7.5 delta sleeves
contributed approximately USD 775,934, USD 872,558 and USD 848,891 net. This
supports the strategy's diversification across nearby deltas, even though the
combined performance was below the official benchmark.

## Defects discovered during validation

Several early results were materially overstated or otherwise misleading. All
three final artifacts include every correction below, including the common
non-positive-ask guard.

### 1. A nearest-delta selection is unsafe without a tolerance

The original selector always chose the available contract closest to the target
delta, regardless of how far away it was. On `2020-03-09`, a target near
0.065-0.075 could select a 0.4759-delta contract with quotes around 83/93. Two
sleeves then generated roughly USD 67,577 of artificial profit in an
intermediate run.

The final engine rejects a selected quote whose absolute delta differs from the
target by more than `0.02` and retries at the next frame. The published SPXW
run recorded 12 rejected entry observations; XSP recorded 37,146.

### 2. Historical quotes still require spread validation

Historical data records what was quoted, not whether a displayed market was
tradable or representative. For example, an intermediate `2018-02-05` quote
had bid `0.05` and ask `18.70`. Applying the 60% spread formula would have sold
at `7.51` and created a large fictitious gain.

The final engine rejects entries when `(ask-bid)/mid > 0.50`. It also requires
that same liquidity limit before inferring a profit-target fill inside the
spread. The published runs recorded 17 rejected SPXW entry observations and
54,490 rejected XSP entry observations for this reason.

### 3. Invalid opening observations cannot authorize execution

Many provider rows at the opening frame contain a missing or zero underlying
price. Discarding the entire frame loses useful option marks; pretending the
underlying is current creates false decisions. The final behavior recovers the
last valid underlying from the immediately preceding Cboe session but marks the
frame `EXIT_ONLY`: it can value an existing position but cannot open one.

An intermediate implementation still allowed that recovered frame to prove a
profit-target fill. This was the most consequential execution defect found in
the investigation: results increased dramatically because stale or internally
inconsistent opening observations closed positions too favorably. The final
engine forbids profit-target execution on recovered opening frames and waits
for a normal frame. The SPXW and XSP results respectively recorded 5,091 and
5,210 rejected exit-only profit-target observations.

SPY exposed a second form of the same provider placeholder: an opening frame
could have a valid underlying while an individual option still reported
`bid=0` and `ask=0`. An early SPY run treated the zero ask as directly
marketable and generated thousands of false profit-target exits. The final
engine treats a missing or non-positive short-leg ask as unavailable, holds the
position and waits for executable evidence. This is an engine-wide invariant,
not a WO-only rule, so the same protection applies to ERN naked puts and ERN
put spreads. All three published WO results were regenerated with this guard.

The responses count 1,106,071 invalid-underlying SPXW quote rows, 962 SPY rows
and 837,581 XSP rows. These are option rows, not unique sessions or unique
five-minute frames, so the counts must not be interpreted as days of missing
data.

### 4. Exchange sessions must be data, not an implicit weekday rule

A weekday-only calendar treated holidays and exceptional closures incorrectly
and initially caused the backtest to fail on `2018-12-05`, the national day of
mourning. The final workflow imports and persists the Cboe option-session
calendar, including regular sessions, half days and explicit closures. It also
moves the effective cutoff for an option nominally expiring on an exceptional
closure to the preceding open session.

This prevents closed-market rows and post-close quotes from creating entries,
fills or incorrect expiration handling. Three SPXW and six XSP settlements
still had to be estimated because their required terminal observations were
incomplete or missing; they are reported explicitly rather than silently
treated as exact.

### 5. Drawdown must include open-position lows

WO losses can become very large before expiration. Measuring drawdown only
from closed-trade equity materially understates risk. The final equity curve
records the lowest marked equity observed during each operation, and maximum
drawdown uses those intra-operation lows. This is why the reported drawdown can
be larger than a visual comparison of only the closing equity points suggests.

## Remaining sources of difference

### Five-minute sampling and GTC fills

The largest unresolved methodological difference is time resolution. A limit
order may fill and the replacement position may open between two local frames.
Conversely, touching a theoretical price at one observation does not prove that
a live order was filled.

In the final SPXW result, 5,873 profit targets were directly supported by the
ask and 2,197, or 27.2% of all profit-target exits, were inferred from the
liquid 60%-of-spread rule. SPY inferred 1,393 of 7,052 exits, or 19.8%, while
XSP inferred 1,632 of 6,406, or 25.5%. The number and timing of those exits
changes the next contract, the premium collected and exposure during later
market moves. This compounding effect is sufficient to produce a large
long-run performance gap even when most individual choices appear reasonable.

`ASK_ONLY` is available as a more conservative sensitivity test, but it can
miss genuine GTC fills that occurred between five-minute samples. The published
results use `ASK_OR_LIQUID_60_PERCENT` because it is closer to the official 60%
exit model while still rejecting clearly illiquid quotes.

### Different data and quote treatment

The local backtest uses ThetaData five-minute NBBO and Greeks. Whispertrades
states that its official engine evaluates ten-second intervals, samples
multiple points, smooths fair value and applies proprietary liquidity filters.
Different deltas, quote cleaning and timestamp alignment can select a different
strike even when both engines implement "closest delta" correctly.

### The options portfolio excludes idle-cash yield

The repository now publishes puts-only, calls-only and combined six-sleeve
SPXW results, plus SPY puts-only and combined results. It still gives no return
to idle cash, while WO reports holding
most available cash in VGSH in the live portfolio description. VGSH is not a
position in the linked six-option backtest, so this difference matters when
replicating WO as an invested portfolio but should not be used to explain the
gap against either options-only benchmark.

### Margin and solvency

Sizing follows WO's assumed 20% loss below the short strike, but the engine does
not simulate broker portfolio-margin changes, house requirements, margin calls
or forced liquidation. The backtest can therefore continue through a marked
drawdown that a particular live account might not have sufficient buying power
to survive.

### Capital and whole-contract granularity

SPXW does not scale smoothly at small account sizes. With USD 100,000, each
25%-30% sleeve can be too small to round to a single SPX contract under the
20%-below-strike risk model, producing no trades. Raising capital can add a
whole contract abruptly and expose the account to a specific large loss; this
is why otherwise identical runs at USD 50,000, USD 100,000 or USD 1.7 million
need not have proportional returns or drawdowns.

SPY and XSP reduce the notional step. In the tested data, SPY supplied enough
usable contracts for all three sleeves and makes the modeled strategy viable
from USD 50,000. It is not simply a smaller SPX contract: its options are
American-style and physically settled, and early assignment and resulting
stock positions are outside the engine. XSP avoids those product differences
but introduced a less favorable chain and greater commission drag. Neither
instrument makes SPX results perfectly divisible.

## Why XSP was materially worse than SPXW and SPY

The XSP result is internally plausible but not equivalent to the official SPX
strategy:

- Fixed per-contract commissions consumed USD 20,499 of USD 54,590.32 gross
  XSP P&L, or 37.6%. For SPXW they consumed USD 117,723 of USD 2,615,105.61,
  or 4.50%; for SPY they consumed USD 34,963 of USD 135,605.13, or 25.8%.
- XSP produced 37,146 delta rejections and 54,490 entry-spread rejections,
  versus only 12 and 17 for SPXW and 235 and zero for SPY. This indicates much
  poorer availability of a clean contract near the target in the stored XSP
  chain.
- XSP had only two trades in 2017 and its first published trade was in July,
  making its early data coverage different from SPXW.
- Smaller contracts improve sizing granularity, but more contracts are needed
  for the same exposure and each contract incurs the same configured fee.

These effects explain why XSP achieved only 5.58% CAGR with 31.16% drawdown
despite following the same strategic rules. They also explain why changing XSP
capital can improve or worsen percentage performance discontinuously.

## What the results do and do not establish

The tested evidence supports describing each mode as a **WO replication at the
published-rule level**, not an exact reproduction of the official backtests.
Puts and calls reproduced the expected high-win-rate, asymmetric payoff shape,
and the combined result recorded the intended diversification benefit in the
tested period. Its 97.77% win rate still coexisted with a 21.43% drawdown because
expiration losses were orders of magnitude larger than normal winners.

It does not establish the official magnitude of performance. In the published
local artifacts, both SPXW puts-only and puts-plus-calls returned less and drew
down more than their corresponding official backtests. SPY made both the
three-sleeve and six-sleeve models mechanically viable with USD 50,000, while
XSP was substantially weaker. For a conservative small-account interpretation,
SPY puts-only is preferred: combined SPY adds return, but its small Calmar
improvement does not compensate for the modeled 160% gross allocation, higher
drawdown and fees, call-fill sensitivity and unmodeled assignment/margin
complexity. The results now share the same non-positive-ask execution
invariant. The remaining gaps are most plausibly the cumulative result of
different periods, products, quote sources, ten-second versus five-minute
execution, proprietary liquidity treatment, whole-contract timing and other
non-public implementation details.

Accordingly, the published local results should be read as reproducible
independent tests of the public WO rules, not as verification of the official
returns. The calls result is specifically a modeled estimate rather than a
strict lower bound because 2,289 profit-target observations rely on the local
USD 0.10 absolute-spread exception. `ASK_ONLY` remains the conservative
sensitivity case for that execution uncertainty.


---

📡 free trading signals — daily picks → [https://194-242-56-10.sslip.io/m/gh](https://194-242-56-10.sslip.io/m/gh)
