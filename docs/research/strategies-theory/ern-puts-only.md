# Early Retirement Now (ERN) puts-only approximation

`EARLY_RETIREMENT_NOW_PUTS_ONLY` is a mechanical approximation of the modern
Early Retirement Now (ERN) short-put approach. It models two optional sleeves
and deliberately excludes calls, tactical long-DTE puts and discretionary
entries.

Reference: [Early Retirement Now (ERN) option strategy series](https://earlyretirementnow.com/options/).

In plain terms, the overnight sleeve sells a very low-delta put near the close
and normally carries it into the next session. The optional same-day sleeve
can add another put near the following open, but only when the overnight
position passes the configured safety check. Positions expire or leave through
a modeled stop-limit order. This turns ERN's judgment-based process into rules
that another researcher can run repeatedly.

## Modes

| `ernPutMode` | Included sleeves |
| --- | --- |
| `BOTH` | Overnight next-expiration put and same-day put |
| `ONE_DTE_ONLY` | Overnight next-expiration put only |
| `ZERO_DTE_ONLY` | Same-day put only |

The overnight sleeve looks for the nearest expiration after the trading date
between 15:30 and 16:00 New York time. The 0DTE sleeve looks for a same-day
expiration between 09:30 and 10:00. Each sleeve can enter at most once per
trading day.

## Candidate eligibility

Both sleeves require:

- the requested underlying and a put contract;
- an OTM strike below the observed underlying price;
- positive bid, valid bid/ask spread and non-zero absolute delta;
- absolute delta no greater than the sleeve maximum.

The entry credit is the observed bid. IV/VIX is calculated as option implied
volatility multiplied by 100 and divided by the prior known VIX close.

## Candidate ranking and safety

The request uses `ernOneDteSafetyEnabled` for the overnight sleeve and
`ernZeroDteSafetyEnabled` for the same-day sleeve. See the
[API parameter reference](../../technical/reference/api.md#ern-safety-and-stop-fields)
for their defaults and related fields.

When the corresponding safety flag is `false`, candidates are ranked
lexicographically by distance from target premium, then target delta, then
target IV/VIX, followed by the higher bid. Minimum-credit and minimum-IV/VIX
fields are ignored.

When the flag is `true`:

1. minimum credit and minimum IV/VIX become hard entry filters;
2. the candidate score is the sum of normalized distances from premium, delta
   and IV/VIX targets;
3. the lowest score wins, with higher bid as tie-breaker.

If no candidate satisfies every active filter, the strategy waits for a later
five-minute frame inside the entry window. It does not force a trade.

## Interaction between sleeves

In `BOTH` mode, an open overnight put blocks the same-day sleeve when its
current quote is missing or when it is:

- ITM;
- above 0.10 absolute delta;
- at or above five times its entry premium; or
- already responsible for triggering the overnight stop that day.

This prevents the model from adding the 0DTE put while the overnight position
is already in danger.

## Position size

Naked-put quantity is capped by both:

- target notional leverage: `net liquidation * target leverage / contract
  notional`;
- a Reg-T-like estimated-margin assessment using the configured stress and
  floor percentages, risk budgets, available-funds budget and
  `maximumContracts`.

The two sleeves receive separate per-trade budgets. Aggregate broker margin
expansion is not reproduced.

The published SPXW requests target 3.5x notional leverage for 1DTE and 1.75x
for 0DTE. These are sizing ceilings, not constant realized leverage: estimated
margin, available funds, risk budgets and `maximumContracts` can all reduce the
quantity. They also do not reproduce broker portfolio margin or liquidation.

There is no published USD 50,000 naked-put scenario. One SPXW contract is too
coarse for a smooth small-account comparison under these rules, and exploratory
XSP runs did not produce a positive annualized return. The defined-risk spread
is the repository's retained ERN capital-reduced test.

## Stop-limit exit

Each sleeve is held to settlement unless its persistent stop-limit executes.

```text
stop debit  = entry credit * stop-loss premium multiple
limit debit = stop debit + optionTickSize * offset ticks
```

Once an observed ask reaches the stop debit, the limit remains active. If the
ask is above the limit, no unlimited market fill is assumed and the position
stays open. If a later frame returns to or below the limit, the model
conservatively records the short leg at the limit rather than granting the more
favorable observed ask.

The engine treats a missing or non-positive short-leg ask as unavailable for
both valuation and execution. A provider placeholder such as `bid=0, ask=0`
therefore cannot trigger or fill an ERN stop; the position waits for a valid
ask or settlement.

`optionTickSize` is the monetary value of one offset tick. It defaults to
`0.05`; examples set it explicitly for the requested product.

## Important defaults

| Parameter | 1DTE default | 0DTE default |
| --- | ---: | ---: |
| Target premium, XSP | 0.015 | 0.01 |
| Target premium, other underlyings | 0.15 | 0.10 |
| Target delta | 0.0032 | 0.0039 |
| Maximum delta | 0.01 | 0.015 |
| Target IV/VIX | 2.0 | 1.5 |
| Target notional leverage | 3.5x | 1.75x |
| Stop multiple | 15x | 15x |
| Stop-limit offset | 3 ticks | 3 ticks |
| Safety enabled | false | false |

The published SPXW 0DTE examples intentionally use a USD 0.20 target, USD 0.15 hard
minimum credit and enabled safety filters. Always use the effective parameters
echoed by the response when interpreting a result.

## Limitations

- Exact ERN stop-limit parameters are not publicly specified; these are
  configurable modeling choices.
- XSP is a one-tenth-size implementation proxy, not a claim about the author's
  actual instrument.
- Calls and discretionary behavior are absent.
- Five-minute observations can miss triggers, gaps and fills between frames.
