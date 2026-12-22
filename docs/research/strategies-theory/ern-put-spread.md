# Early Retirement Now (ERN) put-spread adaptation

`EARLY_RETIREMENT_NOW_PUT_SPREAD` is a defined-risk adaptation of the
[Early Retirement Now (ERN)](https://earlyretirementnow.com/options/)
overnight short put. The protective lower put is a project-specific addition;
it is not presented as part of the author's naked-put strategy.

In plain terms, the strategy sells the ERN-style overnight put and buys a
lower-strike put with the same expiration. The long put caps contractual loss,
but its cost reduces the entry credit and causes many otherwise valid naked-put
entries to be skipped. This document therefore describes an ERN-inspired
capital-reduced experiment, not an official ERN strategy.

The mode accepts any requested underlying for which matching option quotes and
the exact configured spread width exist. It supports only
`ernPutMode = ONE_DTE_ONLY`.

## Entry

- Entry window: 15:30-16:00 New York time.
- At most one entry per trading date.
- The short put uses the same OTM, delta, premium and IV/VIX candidate rules as
  the ERN 1DTE sleeve.
- The nearest expiration strictly after the trading date is selected.
- The long put must have the same expiration and exactly
  `short strike - ernSpreadWidthPoints`.
- Conservative entry credit is `short bid - long ask`.
- `ernMinimumNetCredit` is always enforced, regardless of the safety flag.
- When safety is enabled, minimum short credit and minimum IV/VIX are also hard
  filters and balanced normalized ranking is used.

If the exact long strike is absent, or the resulting credit is too small, no
spread is opened on that frame.

## Position size

Maximum loss per spread is:

```text
(spread width - entry net credit) * contract multiplier
```

Quantity is bounded by that defined loss, `maxRiskPerTradePercent`, available
funds, and `maximumContracts`. Naked-margin stress/floor and target-notional
leverage do not size this strategy.

## Exit

- Current spread debit is modeled as `short ask - long bid`, bounded between
  zero and the spread width.
- A missing or non-positive short-leg ask makes the spread quote unavailable
  for valuation and execution. A `bid=0, ask=0` provider placeholder cannot
  trigger or fill the stop.
- The stop trigger and persistent limit are based on the short put, using the
  same configurable premium multiple, tick size and offset as the ERN naked put.
- Both legs close together when the short-leg stop-limit becomes executable.
- If the limit was triggered on an earlier frame, the short fill is recorded at
  its limit and the current long bid is used.
- Otherwise the spread is held to settlement.

Historical combo-order NBBO, queue position and fill priority are unavailable,
so leg-level NBBO is intentionally conservative.

## Example widths

- SPXW large-capital example: 50 points.
- SPXW USD 50,000 example: 50 points.

These are request choices, not universal defaults. The service default is 25
points and a minimum net credit of 0.10.

## USD 50,000 interpretation

The reduced-capital scenario uses a 50-point SPXW spread and limits one trade's
maximum-loss budget to 10% of the USD 50,000 starting capital. At the minimum
USD 0.10 net credit, one spread has a modeled maximum loss of USD 4,990, so the
budget can admit one spread rather than an uncovered SPXW put.

This demonstrates that defined risk makes the position mechanically testable
with less capital. It does not establish that USD 50,000 is sufficient or
appropriate for live trading: broker buying-power rules, mark-to-market stress,
fees and execution can differ from the model. Because the USD 1,000,000 example
opens 20 spreads wherever this scenario opens one, their published percentage
returns are proportional rather than independent evidence.

See the [USD 50,000 request](../examples/ern/spreads-spxw-50k.json) and its
[complete response](../results/ern/spreads-spxw-50k.json).

## Limitations

- The protective leg changes both risk and performance relative to a naked ERN
  put.
- Exact-width contracts may not exist for every underlying or date.
- Five-minute leg quotes cannot reproduce live combo execution.
- Broker house margin and forced liquidation are not simulated.
