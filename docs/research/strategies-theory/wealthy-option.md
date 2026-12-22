# WealthyOption (WO) replication

The three `WEALTHY_OPTION_*_REPLICATION` strategies model the publicly
described WealthyOption (WO) option portfolio as independent put and call
sleeves: `WEALTHY_OPTION_PUTS_REPLICATION` runs three puts,
`WEALTHY_OPTION_CALLS_REPLICATION` runs three calls, and
`WEALTHY_OPTION_PUTS_AND_CALLS_REPLICATION` runs all six. Returns on idle cash
are excluded.

Reference: [WealthyOption (WO)](https://wealthyoption.com/).

In plain terms, the model keeps three separate short puts open. Each sleeve
uses a different low-delta strike and closes after earning its own profit
target. A winning sleeve can open a replacement while the others remain open;
a losing position is held to expiration. The result is typically many small
wins interrupted by much larger expiration losses.

## Put sleeves

| Target absolute delta | Profit target | Portfolio allocation |
| ---: | ---: | ---: |
| 0.055 | 74% of entry credit | 25% |
| 0.065 | 72% of entry credit | 30% |
| 0.075 | 69% of entry credit | 25% |

Each sleeve tracks its own position and can therefore enter or exit
independently.

## Call sleeves

| Target absolute delta | Profit target | Portfolio allocation |
| ---: | ---: | ---: |
| 0.020 | 78% of entry credit | 25% |
| 0.025 | 80% of entry credit | 30% |
| 0.030 | 83% of entry credit | 25% |

Calls and puts operate independently rather than opening and closing as paired
strangles. The six-sleeve mode therefore has 80% modeled allocation on each
side. WO describes the calls as requiring little or no additional buying power
only under Portfolio Margin; the engine does not reproduce that broker
relationship.

## Entry

- Put entries begin at 09:34 New York time. Calls may enter from the first
  normal market frame but never at or after 15:00 New York time.
- A 09:30 frame whose complete option chain has a missing or zero underlying
  is retained only for exits and mark-to-market. It uses the last valid
  underlying from the immediately prior Cboe session and cannot open a trade.
- Eligible contracts are OTM puts with 1-4 calendar DTE, a positive bid and a
  valid bid/ask spread.
- The nearest eligible expiration is selected first.
- Within that expiration, the strategy selects the quote closest to the
  sleeve's target absolute delta, breaking ties with the higher bid.
- The selected quote is rejected when its absolute delta differs from the
  sleeve target by more than `woMaximumDeltaDeviation` (`0.02` by default), or
  when `(ask-bid)/mid` exceeds `woMaximumRelativeSpread` (`0.50` by default).
  The sleeve waits for the next available five-minute frame instead of choosing
  another strike from the rejected frame.
- The entry guard remains relative-spread-only on both sides. The absolute
  call threshold described under exits does not make a wide entry eligible.
- New 0DTE entries are forbidden. An existing position can still be observed
  and settled on expiration day.
- Put entry fill is modeled at `ask - 60% * spread`; call entry fill uses
  `ask - 65% * spread`, matching the published six-position backtest.

## Position size

The model assumes risk per contract of:

```text
short strike * 20% * contract multiplier
```

Quantity is the sleeve allocation divided by that assumed risk and rounded to
the nearest whole contract, with half-contract ties rounded up. This matches
the allocation rounding documented by the reference backtester. This is not a
broker margin calculation. Portfolio Margin expansion, house requirements,
liquidation and margin calls are not simulated.

## Exit

- Each sleeve maintains a good-till-cancelled buy-to-close limit matching its
  profit target.
- When the observed ask is at or below the GTC limit, execution is directly
  marketable and recorded conservatively at the limit regardless of spread.
- `woProfitTargetFillMode=ASK_ONLY` requires that direct ask evidence and never
  infers execution inside the spread.
- The default `ASK_OR_LIQUID_60_PERCENT` mode can additionally infer execution
  when the sleeve's spread model reaches the limit and the quote passes
  `woMaximumRelativeSpread`: `bid + 60% * spread` for puts and
  `bid + 65% * spread` for calls. The enum name is retained for API
  compatibility with the original put-only implementation.
- For calls only, an inferred profit-target observation also passes liquidity
  when its absolute spread is at most USD 0.10, even if its relative spread is
  above 50%. This treats low-premium one- or two-tick markets such as
  `0.10 / 0.20` as usable while still rejecting genuinely wide quotes. Directly
  marketable asks continue to fill independently of either spread guard.
- A quote with a missing or non-positive ask is unavailable for execution. In
  particular, a provider placeholder with `bid=0` and `ask=0` cannot prove a
  profit-target fill even when the underlying value makes the frame otherwise
  usable.
- A rejected observation holds the position and marks the short conservatively
  at its ask.
- A recovered 09:30 `EXIT_ONLY` frame cannot prove a profit-target fill, even
  when its ask reaches the limit. It marks the position conservatively at the
  ask and execution waits for a normal frame with a valid underlying.
- Losing positions are held to expiration; this mode has no stop-loss or roll.
- Buy-to-close commission is waived when the closing debit is USD 0.05 or less.
- A nominal one-minute re-entry delay becomes the next available five-minute
  frame.
- On normal sessions, expiration settlement is modeled at 16:00. On Cboe half
  days it is modeled at 13:00; holidays and post-close observations are
  excluded. These times come from the persisted session dataset; incomplete
  calendar coverage aborts the backtest.
- If an expiring put remains open during the final ten minutes of the modeled
  session, its replacement may overlap it until settlement. The window is
  therefore 15:50-16:00 normally and 12:50-13:00 on a half day. Calls do not
  use this overlap because it is absent from the published call configuration.
- Historical execution obtains each session's close from the persisted
  `SPXW_XSP` calendar dataset, including explicit closed dates and exceptional
  closures. The Java ruleset is used to materialize imports, not as a silent
  runtime fallback.
- If an option retains a nominal expiration on an exceptional closed date, its
  effective expiration cutoff and final-ten-minute overlap window move to the
  immediately preceding open session. This covers the December 5, 2018 SPX/XSP
  weekly series, whose last trading and end-of-day settlement calculation were
  moved to December 4 while their explicit expiration dates remained unchanged,
  as specified in [Cboe notice C2018120300](https://cdn.cboe.com/resources/schedule_update/2018/Cboe-to-Observe-National-Day-of-Mourning-on-Wednesday-December-5-2018.pdf).
- The 16:00/13:00 close is a conservative observation and settlement cutoff
  for this replication. It is not a claim that every Cboe SPX/XSP series stops
  trading at that time.

## Deliberately ignored filters

The WO replication does not apply the application's VIX threshold, event-risk,
minimum-credit, stop-loss, roll, or daily/monthly loss rules. VIX history is
still required by the shared historical dataset, but it does not select entries
for this mode.

## Reduced-capital SPY and XSP tests

The USD 50,000 scenarios use SPY and XSP because their contract notionals are
approximately one tenth the size of SPX, while all three products retain a USD
100 contract multiplier. This gives the three sleeves room to size
independently where SPXW would be too coarse at the same capital.

The SPY results demonstrate that WO is mechanically viable with USD 50,000
under the repository's modeled 20%-adverse-move sizing. The three-put mode
produced a 12.21% annualized return with a 21.10% maximum drawdown. The combined
six-sleeve mode produced 14.91% annualized with a 23.64% drawdown. SPY also
provided substantially better usable quote availability than XSP in the
stored dataset.

This is a feasibility and account-size test, not a scaled copy of SPXW or a
recommended live minimum. [Cboe specifies that ETP options are American-style
and physically settled](https://www.cboe.com/exchange-traded-stock); the engine
models SPY expiration by intrinsic value and does not reproduce early
assignment, stock delivery, broker margin expansion or forced liquidation. XSP
avoids early assignment and stock delivery but has its own strikes, quotes and
liquidity. Fixed per-contract commissions consume a larger share of both
smaller products' premiums, and whole-contract rounding changes exposure in
steps rather than in exact proportion to capital.

## Published artifacts

The tested artifacts are:

- [SPXW puts-only request](../examples/wealthy-option/spxw-puts-large-capital.json)
  and [complete response](../results/wealthy-option/spxw-puts-large-capital.json);
- [SPXW calls-only request](../examples/wealthy-option/spxw-calls-large-capital.json)
  and [complete response](../results/wealthy-option/spxw-calls-large-capital.json);
- [SPXW puts-and-calls request](../examples/wealthy-option/spxw-puts-and-calls-large-capital.json)
  and [complete response](../results/wealthy-option/spxw-puts-and-calls-large-capital.json);
- [SPY with USD 50,000 request](../examples/wealthy-option/spy-puts-50k.json) and
  [complete response](../results/wealthy-option/spy-puts-50k.json);
- [SPY puts-and-calls with USD 50,000 request](../examples/wealthy-option/spy-puts-and-calls-50k.json)
  and [complete response](../results/wealthy-option/spy-puts-and-calls-50k.json);
- [XSP with USD 50,000 request](../examples/wealthy-option/xsp-puts-50k.json) and
  [complete response](../results/wealthy-option/xsp-puts-50k.json).

## Limitations

- Five-minute quotes cannot prove intrabar limit fills. `ASK_ONLY` is the more
  conservative comparison mode, while `ASK_OR_LIQUID_60_PERCENT` assumes some
  execution improvement within a sufficiently narrow observed spread.
- The delta/spread checks are conservative data-quality safeguards for this
  replication, not rules claimed to be published by WealthyOption. Chain
  completeness is not yet a hard filter and volume is unavailable in the
  stored quote schema.
- The side-specific 60% put and 65% call spread assumptions are embedded in
  entry and exit prices, not in the response's explicit `totalSlippage` field.
- Each option side allocates 80% in total under its assumed 20% adverse-move
  sizing model. The combined six sleeves therefore represent 160% gross
  modeled allocation and assume the Portfolio Margin offset described by WO;
  unused cash earns no return and broker buying power is not simulated.
- SPY is an American-style, physically settled ETF option. Early assignment,
  resulting stock positions and their funding costs are not modeled.
- XSP is a smaller-instrument comparison, not an exact SPXW substitution.

Ready-to-run bodies and their published responses are listed in
[Tested strategies](../README.md).

The [API parameter reference](../../technical/reference/api.md#wealthyoption-wo-fields)
distinguishes the request fields that affect WO from the replication rules that
are currently fixed in code.


---

[📡 free trading signals — daily picks](https://194-242-56-10.sslip.io/m/gh)
