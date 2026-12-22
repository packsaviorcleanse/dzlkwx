# Early Retirement Now (ERN) puts postmortem

This postmortem evaluates how faithfully `EARLY_RETIREMENT_NOW_PUTS_ONLY`
reproduces the publicly described Early Retirement Now (ERN) short-put
strategy. It also evaluates `EARLY_RETIREMENT_NOW_PUT_SPREAD`, a defined-risk
adaptation developed in this repository.

The comparison is methodological first and numerical second. ERN has changed
the strategy over time, and the formal backtests published in 2020 and 2021 do
not test the same rules as the author's current 0DTE and 1DTE trading.

## Executive conclusion

`EARLY_RETIREMENT_NOW_PUTS_ONLY` is a **reasonable mechanical approximation of
the modern ERN put-selling core**, especially its overnight 1DTE sleeve. It is
not an exact trade-for-trade replica, a replica of the older ERN backtests, or
a replica of the author's complete options activity.

The implementation closely matches the modern choice of SPX options, very
short expirations, low premiums and deltas, entries near the close for 1DTE
puts and near the open for 0DTE puts, and IV/VIX targets. Its largest departures
are the deterministic contract ranking, use of the previous official VIX
close, a fixed modeled stop-limit rule, five-minute quote resolution, simplified
margin, and the absence of discretionary decisions.

The 1DTE result reproduced the expected payoff pattern and supplied most of the
local return. The standalone 0DTE result was only marginally profitable and was
far more sensitive to stops, gaps and five-minute execution. The combined mode
benefited from refusing some 0DTE entries while an overnight put was in danger.

`EARLY_RETIREMENT_NOW_PUT_SPREAD` should be described as an **ERN-inspired
defined-risk adaptation**, not an ERN replication. Its 50-point protective put
on every qualifying 1DTE position is materially different from both the naked
short-put core and the occasional 30-180 DTE spreads described by ERN.

| Local scenario | Local result | Closest official reference | Interpretation |
| --- | --- | --- | --- |
| 0DTE and 1DTE naked puts | 1.55% annualized; 1.81% maximum drawdown | Live options overlay: 7.06% CAGR and 2.30% annualized volatility | The periods, capital base and discretionary activity are not equivalent. |
| 1DTE naked puts | 1.30% annualized; 1.80% maximum drawdown | Older ERN backtests use different schedules, deltas and exits | This sleeve has the strongest rule-level fidelity and supplies most local return. |
| 0DTE naked puts | 0.13% annualized; 1.19% maximum drawdown | No equivalent fixed-capital modern ERN backtest | The local result is highly sensitive to gaps and five-minute stop execution. |
| 50-point put spread | 0.17% annualized; 1.70% maximum drawdown; 188 trades | No equivalent ERN benchmark | This is a defined-risk research adaptation, not a replication. |

## Evidence and inputs

The published requests cover `2017-01-01` through `2026-08-01`; usable market
observations run from `2017-01-03` through `2026-07-31`. They use SPXW
ThetaData NBBO and first-order Greeks sampled at five-minute intervals, the
persisted Cboe session calendar, and the last official Cboe VIX close strictly
before each simulated trading date.

| Scenario | Request | Complete response |
| --- | --- | --- |
| Naked puts, 0DTE and 1DTE | [Request](../examples/ern/puts-spxw-large-both.json) | [Result](../results/ern/puts-spxw-large-both.json) |
| Naked puts, 1DTE only | [Request](../examples/ern/puts-spxw-large-one-dte.json) | [Result](../results/ern/puts-spxw-large-one-dte.json) |
| Naked puts, 0DTE only | [Request](../examples/ern/puts-spxw-large-zero-dte.json) | [Result](../results/ern/puts-spxw-large-zero-dte.json) |
| 50-point spread, USD 50,000 | [Request](../examples/ern/spreads-spxw-50k.json) | [Result](../results/ern/spreads-spxw-50k.json) |
| 50-point spread, USD 1,000,000 | [Request](../examples/ern/spreads-spxw-large.json) | [Result](../results/ern/spreads-spxw-large.json) |

All five reruns use the same documented execution assumptions and were not
generated from separate ERN branches. Their requests and results are indexed in
[tested strategies](../README.md).
The exact implemented rules are specified in [ERN puts-only
theory](../strategies-theory/ern-puts-only.md) and [ERN put-spread
theory](../strategies-theory/ern-put-spread.md).

The result warnings record the sampling, invalid rows, estimated settlements,
VIX policy and execution assumptions. Official ERN sources cited below were
reviewed on `2026-08-09`.

## There are two different official benchmarks

### The older formal backtests

ERN's [2018-2020 backtest](https://earlyretirementnow.com/2020/06/17/passive-income-through-option-writing-part-5/)
modeled SPY puts opened three times a week, selected near 5 delta, used roughly
2-2.5 times leverage and held positions to expiration. It reported a CAGR range
of 7.03% to 9.79% for that leverage range. Its hold-to-expiration sample had
330 trades and 11 losers: only 3.33% of trades lost money, but those losses
consumed 44.57% of gross gains.

The [2016-2021 follow-up](https://earlyretirementnow.com/2021/11/10/passive-income-through-option-writing-part-9-2016-2021-backtest-guest-post-by-spintwig/)
tested 5-delta and 10-delta variants at several leverage levels. The 10-delta
variants produced higher CAGR and drawdown, while 5-delta variants produced
better risk-adjusted returns.

Those are useful evidence for the broad short-put thesis, but they are not a
numerical benchmark for this repository. They use different underlyings,
periods, deltas, expiration schedules, leverage and exit rules.

### The modern live strategy

The current [ERN options overview](https://earlyretirementnow.com/options/) and
the [2024](https://earlyretirementnow.com/2025/01/14/options-trading-series-part-13-year-2024-review/comment-page-1/)
and [2025](https://earlyretirementnow.com/2026/01/30/options-trading-series-part-14-year-2025-review/)
reviews describe a different implementation:

- overnight SPX puts written near the close and expiring the next trading day;
- additional same-day puts near the open when the overnight position appears
  safe;
- very low target premiums and absolute deltas;
- IV targets of roughly 2 times VIX for 1DTE puts and 1.5 times VIX for 0DTE
  puts;
- stop orders as risk control, with discretionary decisions during unusual
  volatility;
- optional 0DTE calls, rare 1DTE calls, and tactical 30-180 DTE puts or spreads.

This modern live description is the real design reference for
`EARLY_RETIREMENT_NOW_PUTS_ONLY`. The official annual reviews publish dollar
profits and premium-capture rates, not a backtest with a fixed initial capital
and rules sufficient to reproduce every trade. They therefore cannot supply a
directly comparable long-run CAGR.

ERN's current overview nevertheless publishes aggregate statistics for the
options component from January 2018 through September 2025: 7.06% CAGR, 2.30%
annualized risk and a 3.08 Information Ratio. Here, risk means annualized return
volatility, not maximum drawdown or capital at risk. These are live,
discretionary results net of transaction costs and exclude the return of the
underlying portfolio.

## Rule-by-rule fidelity

| Area | Fidelity | Assessment |
| --- | --- | --- |
| Instrument | High for daily expirations | The repository uses cash-settled SPXW options with the SPX multiplier. ERN trades SPX and occasionally uses the standard third-Friday AM settlement; the local SPXW scenario focuses the weekly/daily series and does not reproduce those occasional AM trades. |
| 1DTE timing | High | Entries are sought from 15:30 to 16:00 New York time. ERN reports writing most overnight puts in the final hour, usually close to the market close. |
| 0DTE timing | High | Entries are sought from 09:30 to 10:00. ERN reports that most same-day puts are sold in the first 15-30 minutes, with occasional later trades. |
| Expiration | High for the modern core | The nearest expiration strictly after the current date is used for the overnight sleeve and same-day expiration for 0DTE. Friday-to-Monday is still one trading session of risk. |
| 1DTE premium and delta | High as a target | The request targets USD 0.15 and 0.0032 delta, close to ERN's 2025 average premium of USD 0.171 and average delta of 0.0032. Actual ERN strikes and premiums vary with conditions. |
| 0DTE premium and delta | Moderate | Delta 0.0039 matches ERN's 2025 average, but the published local tests target USD 0.20 with a USD 0.15 hard minimum. ERN reported mostly USD 0.10 same-day puts in 2024 and 2025. The local scenario is therefore more selective and seeks more premium. |
| IV/VIX | Moderate | The 2.0 and 1.5 targets match ERN's rules of thumb. The backtest uses the previous official VIX close to prevent look-ahead; ERN observes the then-current VIX. This difference matters most after overnight volatility changes. |
| Strike selection | Moderate | The engine deterministically ranks premium, delta and IV/VIX. ERN explicitly describes combining several criteria, making compromises and using experience. A deterministic selector cannot reproduce that discretion. |
| Entry fill | Conservative approximation | The model receives the observed bid at one five-minute frame. A live limit order, quote changes and fills between frames are unavailable. |
| Stop behavior | Low to moderate | ERN confirms using stops but does not publish exact universal parameters. The repository models a fixed 15-times-premium trigger and a persistent buy limit three USD 0.05 ticks above it. This is an explicit research assumption, not a recovered ERN rule. |
| 0DTE risk gate | Close in intent | The engine skips a same-day put if the overnight put lacks a quote, is ITM, exceeds 0.10 delta, exceeds five times its entry premium or triggered its stop. ERN likewise pauses 0DTE puts when overnight puts appear unsafe, but applies judgment rather than these exact thresholds. |
| Re-entry | Partial | The model permits at most one entry per sleeve and date. ERN sometimes adds positions, double-dips, or re-enters after a stop. |
| Sizing and margin | Moderate | The engine combines target notional leverage with a Reg-T-like estimate and fixed risk/funds limits. ERN discusses capital per contract and actual broker margin. Portfolio margin expansion, house requirements and forced liquidation are not simulated. |
| Calls and tactical trades | Deliberately excluded | Calls are an optional supplement rather than a prerequisite for the put thesis, but excluding them means the result is not the author's total options income. Tactical 30-180 DTE trades are also absent. |
| Idle assets | Excluded | ERN earns stock, bond, preferred-share or cash returns alongside margin-based option writing. The local return gives no yield to unused capital, so total-account return comparisons understate that portfolio component. |
| Put spread | Adaptation only | The local protective put is bought every qualifying 1DTE entry at exactly 50 points below the short strike. ERN's 2024 spreads were occasional 30-180 DTE volatility-spike trades with much wider strikes and at least USD 1 of premium. |

## Final observed results

| Scenario | Ending capital | Total return | Annualized | Max drawdown | Trades | Losers | Win rate | Profit factor |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Naked puts, both sleeves | USD 1,158,493 | 15.85% | 1.55% | 1.81% | 3,198 | 80 | 97.50% | 2.370 |
| Naked puts, 1DTE only | USD 1,131,151 | 13.12% | 1.30% | 1.80% | 1,885 | 39 | 97.93% | 2.807 |
| Naked puts, 0DTE only | USD 1,012,410 | 1.24% | 0.13% | 1.19% | 1,388 | 46 | 96.69% | 1.226 |
| 50-point spread, USD 1,000,000 | USD 1,016,260 | 1.63% | 0.17% | 1.70% | 188 | 3 | 98.40% | 1.887 |
| 50-point spread, USD 50,000 | USD 50,813 | 1.63% | 0.17% | 1.70% | 188 | 3 | 98.40% | 1.887 |

Regenerating all five responses with the common non-positive-ask rule left
ending capital, trade counts and realized P&L unchanged. It delayed one 1DTE
close from `2020-06-12T13:30:00Z` to `13:35:00Z` and corrected several
intra-operation lows. Consequently, overall maximum drawdown moved from
1.8184% to 1.8102% for the combined run and from 1.8138% to 1.7996% for the
1DTE-only run. The 0DTE and both spread summaries were unchanged.

The two spread results are proportional because the large account opened 20
spreads wherever the small account opened one. The maximum loss budget, rather
than broker margin, controls their quantities.

For the combined naked-put result, the 115 monthly returns from January 2017
through July 2026 have 0.6172% annualized sample volatility. Dividing the
1.5489% CAGR by that value gives an Information Ratio of 2.51. Each monthly
return uses the final `equityCurve` observation in that month, carries capital
forward when a month has no observation and annualizes volatility with
`monthly standard deviation * sqrt(12)`. Because those observations occur when
the engine records operations rather than from independent month-end
mark-to-market statements, this is an approximate comparison with ERN's 2.30%
risk and 3.08 Information Ratio.

## What the results reproduced

### The overnight put is the core return source

The standalone 1DTE sleeve earned USD 131,151, compared with only USD 12,410
for standalone 0DTE. In combined mode, the 1DTE sleeve earned USD 133,586 and
the filtered 0DTE sleeve earned USD 24,907. This agrees qualitatively with ERN's
2024 and 2025 descriptions of overnight puts as the bread-and-butter component
and largest contributor.

### Rare losses dominate many small winners

| Scenario | Average winner | Average loser | Largest loss | Net P&L / gross entry credit |
| --- | ---: | ---: | ---: | ---: |
| Both sleeves | USD 87.94 | -USD 1,446.20 | -USD 4,748 | 52.46% |
| 1DTE only | USD 110.36 | -USD 1,861.03 | -USD 2,970 | 58.52% |
| 0DTE only | USD 50.14 | -USD 1,193.04 | -USD 9,720 | 16.60% |
| Spread, USD 50,000 | USD 9.35 | -USD 305.67 | -USD 454 | 38.17% |

The local 97-98% win rates therefore do not imply negligible tail risk. This
matches the older formal ERN backtest, where 3.33% losing trades consumed
nearly half of gross gains. The spread's three losses are too small a sample to
estimate its true tail frequency.

### The 0DTE safety interaction helped

The standalone sleeves contain 1,885 plus 1,388 trades, while combined mode
contains 3,198, or 75 fewer. Combined mode allowed only 1,313 0DTE trades
because the overnight-position gate rejected unsafe overlap. Despite fewer
trades, its 0DTE component earned USD 24,907 versus USD 12,410 standalone.

The result supports the value of ERN's qualitative rule not to add same-day
downside risk when the overnight puts are already threatened. It does not prove
that the repository's exact five thresholds are optimal.

## Differences revealed by the backtest

### 1. The historical 0DTE opportunity set is not stationary

The 0DTE sleeve opened no trades in 2017, 45 in 2018 and 250 in 2025. Cboe did
not provide a five-day SPX expiration schedule for the entire sample; Tuesday
and Thursday expirations were introduced only in 2022. The [ERN 2022
review](https://earlyretirementnow.com/2023/01/09/passive-income-through-option-writing-part-10-year-2022-review/)
also identifies this change as the point when daily 1DTE trading became
possible.

Consequently, a 2017-2026 average mixes different market structures. The weak
standalone 0DTE CAGR is not a clean ten-year test of today's daily strategy.

### 2. Five-minute stop-limit execution is the largest unresolved distortion

Most modeled stop losses close at a predictable debit near the configured
limit. If the observed ask jumps above that limit, however, the engine does not
invent a fill. The order remains active and the option can be held to
settlement. In the standalone 0DTE result, the 2022-08-26 and 2024-04-04
expiration losses were USD 4,748 and USD 9,720, much larger than typical stopped
trades.

This is deliberately conservative, but it is not exact. A live order might
have filled between frames, received a partial fill, or been changed by the
trader. Conversely, observing a tradable price once every five minutes cannot
prove that a fill was available between samples. The uncertainty cannot be
removed without finer quote and order data.

### 3. A fixed stop cannot reproduce ERN's judgment

ERN's 2024 review describes both sides of discretion: the author ignored a
large temporary mark-to-market loss on August 5 and kept the full premium, but
used stops and even re-entered during the December 18 selloff. The local model
must apply the same 15-times-premium rule every day and never make a narrative
judgment about the cause of a move.

This makes the backtest reproducible, but it can create both false exits and
missed exits relative to the author's trades. Stop assumptions should therefore
be treated as a sensitivity parameter, not as an authenticated ERN setting.

### 4. The same target statistics do not identify the same contract

Premium, delta and IV/VIX can point to different strikes, and the author does
not use a published mechanical ranking formula. The local 1DTE selector with
safety disabled prioritizes closeness to premium, then delta, then IV/VIX. The
0DTE published run instead makes minimum premium and IV/VIX hard filters and
uses a balanced score.

This difference is especially important for 0DTE. Requiring at least USD 0.15
while ERN often sold USD 0.10 contracts moves the local strike closer to risk or
causes the engine to skip the day. Matching the reported average delta does not
guarantee matching the actual exposure path.

### 5. VIX is reproducible locally but not contemporaneous

The engine never looks ahead and never inserts a fixed assumed VIX. It uses the
last official Cboe close strictly before the simulated date and rejects it if
it is more than seven calendar days old. This is preferable to an arbitrary
constant and makes another clone reproducible after importing Cboe history.

ERN, however, compares option IV with the VIX visible when the trade is placed.
For a 0DTE trade after a volatile overnight move, yesterday's close can be a
materially different signal. This is an intentional data limitation, not a
claim of exact fidelity.

### 6. Return percentages measure only the overlay

The local USD 1,000,000 account earns nothing on idle capital and caps contract
counts. ERN normally holds return-producing assets in the same margin account
and reports options income as an addition to those portfolio returns. The old
formal backtests also use different leverage definitions.

Therefore, the local 1.55% annualized combined return cannot be compared
directly with the 7.03-9.79% older backtest range or with ERN's recent annual
dollar profits. The numbers answer different questions.

### 7. Same-year premium capture is variable, not consistently matched

For additional context, the standalone local 1DTE premium-capture ratio was
62.72% in 2024 and 64.42% in 2025. ERN reported almost complete overnight-put
capture in 2024 and 94% in 2025. Local 0DTE capture was -60.60% in 2024 and
71.40% in 2025, versus ERN's reported 32.2% and 62.2% respectively.

These are closer comparisons than CAGR because the calendar years match, but
they are still not trade-matched: contract selection, sizing, stops, fills and
discretion differ. The reversal in 0DTE relative performance between 2024 and
2025 is evidence of path sensitivity, not evidence that either implementation
is universally better.

### 8. Defined risk sharply reduces opportunity

The spread found only 188 qualifying trades out of 2,405 candidate trading
days. It requires all naked-put conditions plus an exact long strike 50 points
lower and at least USD 0.10 of net credit after paying the long ask. That is why
it has far fewer trades than the 1DTE naked strategy.

The long leg bounds contractual loss and makes a USD 50,000 SPXW test possible,
but it consumes most of the small short-put premium. The resulting 0.17%
annualized return and three-loss sample do not establish a favorable live
risk/return tradeoff. Nor do they reproduce ERN's occasional long-dated
spreads, which were entered after volatility spikes for much larger credits.

### 9. XSP did not behave as a drop-in replacement

Exploratory ERN runs on XSP did not produce a positive annualized return and
are not retained as published scenarios. XSP improves whole-contract sizing
for small accounts, but it has a different option chain, smaller absolute
premiums, coarser effective ticks and greater commission drag per unit of
notional exposure. The final ERN evidence therefore uses SPXW, the closer match
to the author's actual instrument.

## Data-quality limits that remain visible

The final artifacts processed 189,270 five-minute market frames and 87,202,515
option rows. They report 1,106,071 rows with a missing or non-positive
underlying price. Invalid rows are excluded; a complete 09:30 frame can be kept
as exit-only when the immediately previous Cboe session supplies a valid final
underlying price.

The naked 1DTE and combined runs each contain one estimated expiration because
the required session was incomplete or missing. The 0DTE and spread runs have
none. These controls prevent known bad rows from silently authorizing entries,
but they do not turn five-minute historical NBBO into executable live orders.

Maximum drawdown includes the lowest marked equity observed during each open
operation, not only closed-trade equity. This is important for short options:
a position can recover by settlement after suffering a much larger intraday
loss.

## What the results do and do not establish

The repository is faithful enough to call `EARLY_RETIREMENT_NOW_PUTS_ONLY` an
**ERN modern puts-only approximation**. Fidelity is strongest for the economic
idea and schedule of the overnight 1DTE put, and weaker for exact strike
selection, stop execution, sizing and discretionary risk management.

The tested sample is consistent with several qualitative ERN claims:

- overnight low-delta puts were the primary source of income;
- many small winners coexisted with rare losses many times larger;
- refusing additional 0DTE risk when the overnight position was threatened
  improved the tested combined result;
- the tested very-short-dated implementation recorded low measured drawdowns.

They do not establish the magnitude of ERN's published performance. The local
return is lower than both the older formal backtest and the recent live income
when naively converted to account percentages, but those figures differ in
strategy generation, leverage, capital yield, execution and period. No exact
performance gap can be attributed to one proven defect.

The main empirical warning is the 0DTE sleeve. Under the published local rules,
it added little standalone return and was dominated by a few gap or unfilled
stop-limit events. The 1DTE sleeve was more robust, but its fixed mechanical
stops still captured substantially less premium than ERN reported in 2024 and
2025.

Finally, `EARLY_RETIREMENT_NOW_PUT_SPREAD` is useful for studying bounded loss
and small-account feasibility, but it should remain labeled a **defined-risk
adaptation**. Its low trade count and protective-leg cost make it neither a
substitute for the naked ERN backtest nor a replication of ERN's tactical
30-180 DTE spread activity.


---

[📡 free trading signals — daily picks](https://194-242-56-10.sslip.io/m/gh)
