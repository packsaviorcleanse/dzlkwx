# HTTP API

The research service listens on `http://127.0.0.1:4100` by default. All public
operations use `/api/v1` and return JSON.

## Endpoint summary

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/v1/research/imports/thetadata/status` | Check Theta Terminal and effective import settings. |
| `POST` | `/api/v1/research/imports/thetadata/history` | Import five-minute option history. |
| `POST` | `/api/v1/research/imports/cboe/vix` | Import official Cboe VIX history. |
| `POST` | `/api/v1/research/imports/cboe/sessions` | Persist the Cboe SPXW/XSP session calendar. |
| `GET` | `/api/v1/research/storage` | Inspect database size and coverage metadata. |
| `POST` | `/api/v1/backtests/historical` | Run a synchronous historical backtest. |

## ThetaData status

```powershell
curl.exe http://localhost:4100/api/v1/research/imports/thetadata/status
```

Example response shape:

```json
{
  "provider": "THETADATA",
  "terminalReachable": true,
  "baseUrl": "http://127.0.0.1:25503/v3",
  "requiredOptionsTier": "STANDARD_OR_PRO",
  "defaultUnderlying": "XSP",
  "minimumDte": 0,
  "maximumDte": 4,
  "strikeRange": 100,
  "right": "put",
  "supportedRights": ["put", "call"],
  "historicalInterval": "5m",
  "historicalStartTime": "09:30",
  "historicalEndTime": "16:00",
  "maximumImportCalendarDays": 3660,
  "maximumConcurrentRequests": 4,
  "databaseBatchSize": 2000,
  "archiveRawResponses": false
}
```

The real response also identifies the ThetaData history endpoint. Reachability
does not guarantee entitlement to a particular symbol or date.

## Import ThetaData history

```powershell
@'
{
  "startDate": "2017-01-01",
  "endDate": "2026-08-01",
  "underlying": "SPXW",
  "startTime": "09:30:00",
  "endTime": "16:00:00",
  "strikeRange": 100,
  "right": "put",
  "force": false
}
'@ | curl.exe --request POST `
  --url http://localhost:4100/api/v1/research/imports/thetadata/history `
  --header 'Content-Type: application/json' `
  --data-binary '@-'
```

`startDate` and `endDate` are required and inclusive. Other defaults are shown
by the status endpoint. `right` accepts `put` or `call`; omission uses the
configured `right` shown by the status endpoint. `strikeRange` must be 1-500
and the interval is limited to 3,660 calendar days. The two rights are stored
in independent tables and reimporting one never replaces the other.

| Response field | Meaning |
| --- | --- |
| `provider`, `underlying` | Effective source and root. |
| `right` | Effective option right stored by the request. |
| `startDate`, `endDate`, `interval` | Effective imported range and sampling. |
| `requestedDays` | Calendar days inspected. |
| `importedDays` | Days persisted successfully. |
| `skippedWeekends` | Saturday and Sunday dates skipped. |
| `skippedCompletedDays` | Matching completed imports reused when `force=false`. |
| `daysWithoutExpirations` | Dates without eligible 0-4 DTE expirations. |
| `failedDays` | Dates that could not be persisted. |
| `expirationRequests` | Provider expiration-history requests made. |
| `rowsStored` | Rows inserted by this request. |
| `errors` | Per-day error messages retained in the aggregate response. |

See [importing data](../guides/importing-data.md) for resume and force semantics.

## Import Cboe VIX

```powershell
curl.exe --request POST `
  --url http://localhost:4100/api/v1/research/imports/cboe/vix
```

The official daily VIX CSV is free to download from Cboe. This endpoint does
not require ThetaData, a Cboe account or provider credentials.

The body is optional. With no body, the range begins on January 1 of the year
ten years before the current year and ends today.

```powershell
@'
{
  "startDate": "2017-01-01",
  "endDate": "2026-08-01"
}
'@ | curl.exe --request POST `
  --url http://localhost:4100/api/v1/research/imports/cboe/vix `
  --header 'Content-Type: application/json' `
  --data-binary '@-'
```

When one date is present, both are required. The end date cannot be in the
future. The response reports requested and actual imported dates, parsed and
selected row counts, rows stored for the range, archive path and SHA-256.

## Import Cboe option sessions

```powershell
@'
{
  "startDate": "2017-01-01",
  "endDate": "2026-08-01"
}
'@ | curl.exe --request POST `
  --url http://localhost:4100/api/v1/research/imports/cboe/sessions `
  --header 'Content-Type: application/json' `
  --data-binary '@-'
```

The body is optional and follows the VIX default range. The endpoint stores
one row per calendar date with `OPEN`, `EARLY_CLOSE` or `CLOSED`, including a
seven-day buffer on both sides. The response identifies the ruleset, Cboe
source URL, archive path and SHA-256. Because Cboe's public CSV is limited to
the current schedule, historical rows are materialized from versioned exchange
rules and explicit exceptional closures. A backtest requires complete stored
coverage and never generates missing sessions at runtime.

The response fields `storedStartDate` and `storedEndDate` include the buffers;
`rowsImported` is the generated row count and `rowsStoredForRange` verifies the
post-transaction database count. `ruleset`, `sourceUrl`, `rawFilePath` and
`sha256` preserve provenance.
The stored 09:30-16:00 and shortened 09:30-13:00 windows are methodology
cutoffs for this backtest, not a complete representation of all Cboe sessions.

## Storage coverage

```powershell
curl.exe http://localhost:4100/api/v1/research/storage
```

The response has four sections:

- `database`: configured path, existence and byte/GiB size;
- `optionData`: provider, granularity, row estimate, overall dates, import-run
  counts and per-underlying coverage;
- `vixData`: provider, symbol, daily price count and first/last dates;
- `sessionData`: provider, product, daily row count, first/last dates, ruleset
  and latest ISO-8601 import timestamp.

Each `underlyings` item contains `symbol`, `estimatedStoredRows`,
`coveredTradingDays`, first/last trading dates and last completion timestamp.
Estimates sum the latest completed import metadata for each
underlying/right/date and do not scan either option table. Covered trading days
remain distinct dates, so a day containing both puts and calls counts once.

## Run a historical backtest

```powershell
curl.exe --request POST `
  --url http://localhost:4100/api/v1/backtests/historical `
  --header 'Content-Type: application/json' `
  --data-binary '@docs/research/examples/wealthy-option/spxw-puts-large-capital.json' `
  --output backtest-result.json
```

Use the versioned requests in [tested strategies](../../research/README.md)
whenever possible.
The operation is synchronous and limited to 3,660 calendar days.

### Core and risk fields

| Field | Required/default | Applies to | Meaning |
| --- | --- | --- | --- |
| `startDate` | required | all strategies | First requested date, inclusive. |
| `endDate` | required | all strategies | Last requested date, inclusive. |
| `underlying` | `XSP` | all strategies | Option root, normalized to uppercase. It must match imported history. |
| `strategy` | `WEALTHY_OPTION_PUTS_REPLICATION` | all strategies | WO accepts `WEALTHY_OPTION_PUTS_REPLICATION`, `WEALTHY_OPTION_CALLS_REPLICATION` or `WEALTHY_OPTION_PUTS_AND_CALLS_REPLICATION`; ERN accepts `EARLY_RETIREMENT_NOW_PUTS_ONLY` or `EARLY_RETIREMENT_NOW_PUT_SPREAD`. |
| `initialCapital` | required, > 0 | all strategies | Starting net liquidation used for sizing and performance. |
| `commissionPerContractPerLeg` | required, >= 0 | all strategies | Commission charged per contract, leg and side. |
| `slippagePerContractPerLeg` | `0` | all strategies | Explicit slippage charged per contract, leg and side in addition to the strategy's modeled quote fill. |
| `simulatedAvailableFundsPercent` | Java default `0`; set explicitly | ERN only | Percentage of net liquidation exposed to the ERN risk engine as simulated available funds. WO sizes from net liquidation and sleeve allocations instead. |
| `maxRiskPerTradePercent` | `0.50` | ERN only | Percentage of net liquidation available as the capital-requirement budget for one entry. |
| `maxAvailableFundsPerTradePercent` | `10.00` | ERN only | Percentage of simulated available funds that one entry may consume. |
| `maximumContracts` | `10` | ERN only | Absolute contract or spread quantity ceiling after the other sizing limits. |
| `nakedMarginStressPercent` | `20` | ERN puts only | Underlying-price stress input in the experimental naked-put margin estimate. |
| `nakedMarginFloorPercent` | `10` | ERN puts only | Strike-based floor in the experimental naked-put margin estimate. |
| `optionTickSize` | `0.05` | ERN only | Monetary value of one stop-limit offset tick. |

Always set `simulatedAvailableFundsPercent` explicitly. It is a primitive
request field, so omission becomes zero rather than a strategy-oriented
default.

### WealthyOption (WO) fields

In addition to the core period, underlying, capital, commission and explicit
slippage fields, WO exposes two data-quality limits:

| Field | Default | Meaning |
| --- | ---: | --- |
| `woMaximumDeltaDeviation` | `0.02` | Reject the selected entry when its absolute delta is farther than this from the sleeve target. Valid range: greater than zero through `1.0`. |
| `woMaximumRelativeSpread` | `0.50` | Reject entry and inferred profit-target observations when `(ask-bid)/mid` exceeds this ratio. A profit-target ask already at or below the limit remains directly executable. Valid range: greater than zero through `2.0`. |
| `woProfitTargetFillMode` | `ASK_OR_LIQUID_60_PERCENT` | Controls profit-target evidence. `ASK_ONLY` requires an observed ask at or below the GTC limit. The other mode permits a liquidity-qualified inside-spread inference using the published percentage for that side: 60% for puts and 65% for calls. Its legacy name is retained for API compatibility. |

The remaining strategy rules are fixed by the replication implementation:

The strategy name selects the side. There is no separate request mode field;
the response echoes the derived `woPositionMode` diagnostic.

| Behavior | Fixed value |
| --- | --- |
| Put sleeves | Target absolute deltas `0.055`, `0.065` and `0.075` |
| Put profit targets | `74%`, `72%` and `69%` of entry credit, respectively |
| Call sleeves | Target absolute deltas `0.020`, `0.025` and `0.030` |
| Call profit targets | `78%`, `80%` and `83%` of entry credit, respectively |
| Portfolio allocations | `25%`, `30%` and `25%` per side, respectively |
| Assumed adverse move for sizing | `20%` of strike |
| Contract quantity rounding | Nearest whole contract; half-contract ties round up |
| Eligible expiration | Nearest expiration with 1-4 calendar DTE |
| Entry time | Puts after 09:34; calls from the first normal frame but strictly before 15:00 New York time |
| Modeled session | 09:30-16:00 normally; 09:30-13:00 on Cboe half days |
| Invalid 09:30 underlying | Retained for conservative marking when the immediately prior Cboe session provides a valid last underlying price; it cannot open a trade or prove a profit-target fill |
| Nominal expiration on a closed date | Settlement and overlap use the immediately preceding open session |
| Rejected entry observation | Retry at the next available five-minute frame; do not select another strike from the rejected frame |
| Entry fill | Ask minus 60% of the spread for puts; ask minus 65% for calls |
| Exit observation | Determined by `woProfitTargetFillMode`; a directly marketable ask always closes at the GTC limit |
| Call inferred-exit liquidity | Relative spread at most `woMaximumRelativeSpread`, or absolute spread at most USD `0.10`; the absolute alternative does not apply to entry |
| Expiration overlap | Puts may double during the final ten minutes; calls do not |

Fields marked ERN-only in the previous table do not change WO behavior, even if
they are present in the JSON. See
[WO strategy theory](../../research/strategies-theory/wealthy-option.md)
for entry, sizing, exit and limitation details.

### ERN selection and sizing fields

The fields without `ZeroDte` in their name configure the overnight 1DTE
sleeve. The `ZeroDte` fields configure the same-day sleeve.

| Field | Default | Meaning |
| --- | ---: | --- |
| `ernPutMode` | `BOTH`, or `ONE_DTE_ONLY` for put spreads | Enables `ONE_DTE_ONLY`, `ZERO_DTE_ONLY` or both ERN sleeves. Put spreads support only `ONE_DTE_ONLY`. |
| `ernTargetPremium` | `0.015` for XSP; `0.15` otherwise | Target short-put bid premium for the 1DTE sleeve. |
| `ernTargetDelta` | `0.0032` | Target absolute delta for the 1DTE short put. |
| `ernMaximumDelta` | `0.01` | Hard maximum absolute delta accepted by the 1DTE sleeve. |
| `ernTargetIvToVixRatio` | `2.0` | Target ratio between the option's implied volatility and the latest eligible VIX close. |
| `ernTargetNotionalLeverage` | `3.5` | Target short-put notional divided by net liquidation, used when sizing the 1DTE position. Risk and contract ceilings still apply. |
| `ernZeroDteTargetPremium` | `0.01` for XSP; `0.10` otherwise | Target short-put bid premium for the 0DTE sleeve. |
| `ernZeroDteTargetDelta` | `0.0039` | Target absolute delta for the 0DTE short put. |
| `ernZeroDteMaximumDelta` | `0.015` | Hard maximum absolute delta accepted by the 0DTE sleeve. |
| `ernZeroDteTargetIvToVixRatio` | `1.5` | Target option-IV/VIX ratio for the 0DTE short put. |
| `ernZeroDteTargetNotionalLeverage` | `1.75` | Target short-put notional divided by net liquidation, used when sizing the 0DTE position. Risk and contract ceilings still apply. |

### ERN safety and stop fields

| Field | Default | Meaning |
| --- | ---: | --- |
| `ernOneDteSafetyEnabled` | `false` | Controls 1DTE entry filtering and ranking. When enabled, the 1DTE minimum credit and minimum IV/VIX ratio are hard filters and candidates are ranked by their combined normalized distance from the premium, delta and IV/VIX targets. When disabled, both minimums are ignored and legacy premium-first ranking is used. |
| `ernZeroDteSafetyEnabled` | `false` | Applies the same safety-filter and normalized-ranking behavior to the 0DTE sleeve. |
| `ernOneDteMinimumCredit` | `0` | Minimum 1DTE short-put bid accepted when `ernOneDteSafetyEnabled` is `true`. |
| `ernZeroDteMinimumCredit` | `0` | Minimum 0DTE short-put bid accepted when `ernZeroDteSafetyEnabled` is `true`. |
| `ernOneDteMinimumIvToVixRatio` | `0` | Minimum 1DTE option-IV/VIX ratio accepted when the 1DTE safety flag is enabled. It cannot exceed `ernTargetIvToVixRatio`. |
| `ernZeroDteMinimumIvToVixRatio` | `0` | Minimum 0DTE option-IV/VIX ratio accepted when the 0DTE safety flag is enabled. It cannot exceed `ernZeroDteTargetIvToVixRatio`. |
| `ernOneDteStopLossPremiumMultiple` | `15` | Arms the 1DTE stop when the short put's closing ask reaches this multiple of its entry premium. |
| `ernZeroDteStopLossPremiumMultiple` | `15` | Arms the 0DTE stop when the short put's closing ask reaches this multiple of its entry premium. |
| `ernOneDteStopLimitOffsetTicks` | `3` | Adds this many `optionTickSize` increments to the 1DTE stop trigger to obtain the modeled stop-limit price. |
| `ernZeroDteStopLimitOffsetTicks` | `3` | Adds this many `optionTickSize` increments to the 0DTE stop trigger to obtain the modeled stop-limit price. |

The safety flags affect entries only. Stop-loss and stop-limit fields remain
active regardless of the matching safety flag.

### ERN spread fields

| Field | Default | Meaning |
| --- | ---: | --- |
| `ernSpreadWidthPoints` | `25` | Exact strike distance to the protective put. |
| `ernMinimumNetCredit` | `0.10` | Always-enforced entry net credit. |

The minimum credit must be below the width. Put spreads accept only
`ONE_DTE_ONLY`. The response is described in
[backtest output](backtest-output.md).

## Errors

Input and state errors use problem details. Typical shape:

```json
{
  "type": "about:blank",
  "title": "Invalid request",
  "status": 400,
  "detail": "endDate cannot be before startDate"
}
```

- `400`: malformed or incompatible request values.
- `409`: the operation cannot run with the current data or runtime state.
- Provider, database or unexpected failures can surface as server errors; check
  the application and Theta Terminal logs.


---

📡 free trading signals — daily picks → [https://194-242-56-10.sslip.io/m/gh](https://194-242-56-10.sslip.io/m/gh)
