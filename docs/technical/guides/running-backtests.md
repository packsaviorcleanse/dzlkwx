# Running historical backtests

Historical backtests are synchronous HTTP requests. The application streams
five-minute market frames from SQLite, but the client connection stays open
until the complete result is returned.

## Before running

1. Start the application.
2. Ensure Cboe VIX covers the requested interval, including a prior close for
   the first trading day.
3. Import the Cboe session calendar for the requested interval.
4. Ensure the requested underlying has matching completed ThetaData imports.
5. Choose a request from the [tested strategies](../../research/README.md).

The reader requires the persisted Cboe session calendar. It ignores holidays,
exceptional full closures and observations after 16:00 on a normal day or
13:00 on a half day. A complete 09:30 chain with a zero/missing underlying is
usable only for exits when the immediately prior Cboe session provides a valid
last underlying price; it never authorizes an entry or expiration settlement.
If any required calendar date is absent, the request stops and identifies the
calendar-import endpoint instead of generating a fallback.
When an option retains a nominal expiration on an exceptional closed date, the
engine uses the immediately preceding open session and its close as the
effective last-trading and settlement cutoff. For example, Cboe kept the
December 5, 2018 expiration date but moved the affected SPX/XSP weekly close
and end-of-day settlement calculation to December 4.
The 16:00/13:00 boundaries are deliberate backtest observation cutoffs; they
do not claim to reproduce Global Trading Hours, curb trading or every C1
product's complete venue hours.

## Run an example

```powershell
curl.exe --request POST `
  --url http://localhost:4100/api/v1/backtests/historical `
  --header 'Content-Type: application/json' `
  --data-binary '@docs/research/examples/ern/puts-spxw-large-both.json' `
  --output backtest-result.json
```

`--data-binary` sends the selected request file unchanged. `--output` writes the
raw API response directly to disk, preserving every nested trade, equity point
and warning. Omit `--output backtest-result.json` only when you intentionally
want the potentially large response printed to the terminal.

## Progress logs

The server emits compact `INFO` lines:

```text
BT START | EARLY_RETIREMENT_NOW_PUTS_ONLY | 2017-01-03 -> 2026-08-01 | 0.0% | 0 frames | 0s
BT 6M | EARLY_RETIREMENT_NOW_PUTS_ONLY | 2020-07-01 -> 2026-08-01 | 29.2% | 45678 frames | 42s
BT DONE | EARLY_RETIREMENT_NOW_PUTS_ONLY | 2026-07-31 -> 2026-08-01 | 100.0% | 168094 frames | 154s
```

- `BT START` is written immediately before the first usable market frame enters
  the strategy. Its date can therefore be later than the requested start date.
- `BT 6M` is written after each six processed calendar months.
- `BT DONE` is written when all available frames have been processed.

## Common failures

### Missing or stale VIX

Import the missing Cboe history. The backtester intentionally has no fixed VIX
fallback because that would change candidate selection and could introduce
look-ahead.

### No option rows or insufficient coverage

Check `/api/v1/research/storage`, the underlying spelling and the import
signature. Import SPXW and XSP separately.

### HTTP 400 `Invalid request`

The request contains invalid dates, percentages, deltas, spread width, tick
size or another incompatible combination. The response `detail` describes the
failed rule. The maximum request length is ten years (3,660 days).

### HTTP 409 `Operation not allowed in the current state`

Required data or runtime state is unavailable. Read the response `detail`,
check imports and retry after correcting the state.

## Interpreting a successful response

Always examine all three layers:

1. dataset diagnostics such as trading days, frames and quote rows;
2. the effective parameters echoed in the response;
3. `report`, especially `warnings`, performance metrics, trades and equity
   curve.

The warnings are part of the methodology, not optional console noise. Keep
them with any published result. See [backtest output](../reference/backtest-output.md)
for field definitions.


---

📡 Signals: [free trading signals — daily picks](https://194-242-56-10.sslip.io/m/gh)
