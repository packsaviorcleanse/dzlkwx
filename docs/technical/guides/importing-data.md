# Importing market data

A historical backtest needs three independent datasets:

- five-minute option NBBO, Greeks, IV and underlying observations; the included
  implementation obtains them from ThetaData, but another provider can replace
  that integration;
- official daily VIX OHLC history from Cboe;
- the persisted Cboe SPXW/XSP session calendar.

All three are stored in `data/historical.db`. The schema is created automatically on
application startup.

## Import VIX

The importer downloads the official Cboe CSV, archives it under
`data/raw/cboe/VIX_History.csv` and upserts the selected dates.

This official daily VIX history is freely downloadable and the importer does
not require an account, subscription or credentials.

Default range:

```powershell
curl.exe --request POST `
  --url http://localhost:4100/api/v1/research/imports/cboe/vix
```

During 2026, for example, the default begins at `2016-01-01` and ends on the
current date. Existing VIX dates are updated, so this operation is safe to
repeat.

Fixed reproducible range:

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

Both dates must be supplied together, the end date cannot be in the future and
the CSV must contain at least one selected row.

The backtester uses the latest VIX close strictly before each trading date. It
never uses the current day's close for a morning decision. The prior value must
be no more than seven calendar days old; otherwise the backtest stops instead
of substituting a fixed value.

## Import the Cboe session calendar

Cboe's public holiday CSV exposes the current schedule, not a complete
historical file. To make 2017 onward reproducible, this endpoint materializes
every calendar date from versioned Cboe option-session rules and explicit
exceptional closures. It archives the generated CSV under `data/raw/cboe`,
stores its SHA-256 and upserts the daily rows in SQLite.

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

The importer also stores seven dates before and after the requested interval.
They identify the immediately prior session and expirations near the end of a
backtest. Closed dates are stored explicitly; missing coverage is an error and
is never filled silently while a backtest runs. With no body, the endpoint
uses the same default ten-year interval as the VIX importer.

The response includes the requested range, actual buffered range, ruleset,
stored row count, official source URL, archive path and SHA-256. The
`imported_at` value exposed through storage coverage is written as an ISO-8601
UTC instant. Repeating the import safely replaces matching dates.

This is the backtest's regular-observation calendar, not a representation of
every Cboe trading session. It intentionally models 09:30-16:00 on normal days
and 09:30-13:00 on shortened days because the imported dataset and settlement
logic use those cutoffs. Global Trading Hours, curb trading and any later
non-expiring-series activity are outside the model.

## Import option history

Example for the full published range:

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

Repeat with `underlying = "SPY"` or `underlying = "XSP"` for the small-capital
WO examples. `right` accepts `put` or `call`; when omitted it uses the configured
default, which is `put`. Puts and calls are stored independently in
`theta_put_snapshot` and `theta_call_snapshot`. The importer requests 0-4 DTE
expirations and five-minute snapshots by default. The 0DTE rows are required
to track positions opened on earlier days even when a strategy forbids new
0DTE entries.

### Request fields

| Field | Required | Default | Meaning |
| --- | --- | --- | --- |
| `startDate` | yes | none | First calendar date, inclusive. |
| `endDate` | yes | none | Last calendar date, inclusive. |
| `underlying` | no | `XSP` | ThetaData root requested. |
| `startTime` | no | `09:30:00` | First New York session observation. |
| `endTime` | no | `16:00:00` | Last New York session observation. |
| `strikeRange` | no | `100` | Provider strike-range parameter; valid 1-500. |
| `right` | no | `put` | Option right: `put` or `call`. |
| `force` | no | `false` | Re-download completed days and replace their rows. |

One request is limited to 3,660 calendar days. Weekends are skipped. Holidays
or dates without eligible expirations are reported separately.

### Resume and force behavior

With `force=false`, a day is skipped only when a completed import exists with
the same signature: interval, times, DTE range, strike range and option right.
Failed or incomplete days can be retried.

With `force=true`, the importer downloads the requested day again. In one
database transaction it removes only the matching right's previous
underlying/date rows, inserts the new rows and marks the new run complete. A
call import never deletes puts, and a failed download does not delete previous
completed data.

## Inspect coverage

```powershell
curl.exe http://localhost:4100/api/v1/research/storage
```

Check:

- database existence and size;
- first and last option trading dates for each underlying;
- covered underlying-days and failed/running imports;
- first and last VIX dates;
- `sessionData` first/last dates, ruleset and ISO-8601 import timestamp.

`estimatedStoredRows` comes from the latest completed import metadata for each
underlying, option right and trading date. It deliberately avoids costly
`COUNT(*)` operations over the snapshot tables. A forced reimport replaces
that right's daily contribution rather than double-counting it.

## Storage and raw files

```text
data/
|-- historical.db
|-- raw/
|   |-- cboe/
|   |   |-- VIX_History.csv
|   |   `-- CBOE_Sessions_<start>_<end>.csv
|   `-- thetadata/        # only when raw archiving is enabled
|-- reports/
`-- theta-terminal/
```

Raw ThetaData response archiving is disabled by default because it can consume
substantial disk space. Neither raw option data nor the SQLite database belongs
in Git. Review the provider and exchange licenses before redistributing any
market data. When enabled, option archives are separated under
`data/raw/thetadata/history/put` and `data/raw/thetadata/history/call`.

Existing databases created before the split are upgraded at application
startup: `theta_option_snapshot` is renamed to `theta_put_snapshot` without
copying its rows. The empty legacy tables `historical_option_quote`,
`historical_chain_coverage` and `market_data_import` are removed. The migration
refuses to continue if both the legacy and put tables already contain rows.
