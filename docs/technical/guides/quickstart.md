# Quickstart

This guide takes a clean clone through one historical backtest. Commands use
PowerShell from the repository root.

## 1. Theta Terminal

Theta Terminal is ThetaData's local HTTP service. It authenticates with the
provider, downloads the requested historical option data and exposes it through
`http://127.0.0.1:25503/v3`.

It is not mandatory for the backtest engine, and another market-data provider
can replace it by implementing the equivalent import and historical-data
integration. It is, however, the provider supported by the repository's
included implementation and therefore the path used by this quickstart.

Follow the dedicated [Theta Terminal setup guide](theta-terminal.md) to prepare
the local directory and create a convenient launcher for starting it.

## 2. Build and start the application

In the repository root:

```powershell
.\mvnw.cmd test
.\mvnw.cmd -pl options-research-app -am package
java -jar .\options-research-app\target\options-research-app-0.0.1-SNAPSHOT.jar
```

Keep the application running. It binds to `127.0.0.1:4100` and creates
`data/historical.db` automatically.

## 3. Check Theta Terminal

In another shell:

```powershell
curl.exe http://localhost:4100/api/v1/research/imports/thetadata/status
```

Continue only when `terminalReachable` is `true`.

## 4. Import official VIX history

Official daily VIX history is available free of charge from Cboe. This import
does not require a ThetaData account, subscription or credentials.

```powershell
curl.exe --request POST `
  --url http://localhost:4100/api/v1/research/imports/cboe/vix
```

With no body, the application imports from the first day of the year ten years
before the current year through today. To reproduce a fixed interval, provide
both dates as shown in [importing data](importing-data.md).

## 5. Import the Cboe session calendar

Load the exchange sessions for the same interval. Closed dates are stored
explicitly and the importer adds the buffer needed around the request:

```powershell
@'
{
  "startDate": "2026-01-01",
  "endDate": "2026-01-31"
}
'@ | curl.exe --request POST `
  --url http://localhost:4100/api/v1/research/imports/cboe/sessions `
  --header 'Content-Type: application/json' `
  --data-binary '@-'
```

## 6. Import option history

This example imports one month of SPXW data. Begin with a short range before a
multi-year import.

```powershell
@'
{
  "startDate": "2026-01-01",
  "endDate": "2026-01-31",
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

The published example requests cover `2017-01-01` through `2026-08-01`. Import
the matching underlying and entire period before running them. Import requests
are limited to 3,660 calendar days, so that interval fits in one request.
WO `CALLS_ONLY` requires the same import with `"right": "call"`;
`PUTS_AND_CALLS` requires both put and call imports for the full interval.

## 7. Verify coverage

```powershell
curl.exe http://localhost:4100/api/v1/research/storage
```

Confirm that the requested underlying, VIX and `sessionData` cover the backtest
dates. Option row counts are metadata-based estimates, not live full-table
counts.

## 8. Run and save a backtest

Choose a request from the [tested strategies](../../research/README.md). To save the
full JSON result without transforming it:

```powershell
curl.exe --request POST `
  --url http://localhost:4100/api/v1/backtests/historical `
  --header 'Content-Type: application/json' `
  --data-binary '@docs/research/examples/wealthy-option/spxw-puts-large-capital.json' `
  --output backtest-result.json
```

Long runs log `BT START`, a checkpoint every six processed calendar months and
`BT DONE`. The HTTP request remains open until the backtest completes.

## Next steps

- Read [running backtests](running-backtests.md) before publishing a result.
- Read the matching [strategy theory](../../research/strategies-theory/) before interpreting
  performance.
- Store publishable artifacts under `docs/research/results/`, never under
  `data/`.
