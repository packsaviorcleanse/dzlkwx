# Configuration

Defaults live in
`options-research-app/src/main/resources/application.yml`. Spring Boot
environment variables override the corresponding property by uppercasing the
name and replacing punctuation with underscores.

Example:

```powershell
$env:RESEARCH_DATABASE_PATH = "D:\options-data\historical.db"
$env:THETADATA_MAX_CONCURRENT_REQUESTS = "2"
java -jar .\options-research-app\target\options-research-app-0.0.1-SNAPSHOT.jar
```

## Application and database

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `SERVER_ADDRESS` | `127.0.0.1` | HTTP bind address. |
| `SERVER_PORT` | `4100` | HTTP port. |
| `RESEARCH_DATABASE_PATH` | `./data/historical.db` | SQLite file used by datasource and storage status. |

The SQLite connection enables WAL, a 30-second busy timeout, a 256 MiB page
cache, a 1 GiB mmap ceiling and in-memory temporary storage. The Hikari pool is
limited to one connection to match SQLite's local workload.

Changing `SPRING_DATASOURCE_URL` independently is not recommended: it can make
the datasource disagree with the path reported by the storage endpoint. Use
`RESEARCH_DATABASE_PATH` instead.

## Cboe importers

| Environment variable | Default |
| --- | --- |
| `RESEARCH_CBOE_VIX_SOURCE_URL` | Official Cboe `VIX_History.csv` URL |
| `RESEARCH_CBOE_VIX_RAW_DIRECTORY` | `./data/raw/cboe` |
| `RESEARCH_CBOE_VIX_DEFAULT_YEARS` | `10` |
| `RESEARCH_CBOE_VIX_CONNECT_TIMEOUT` | `PT10S` |
| `RESEARCH_CBOE_VIX_REQUEST_TIMEOUT` | `PT45S` |

Durations use ISO-8601 syntax: `PT45S` means 45 seconds.
`RESEARCH_CBOE_VIX_RAW_DIRECTORY` is shared by the VIX importer and the
generated `CBOE_Sessions_<start>_<end>.csv` calendar archives. The calendar
ruleset and source URL are versioned in code rather than configured at runtime.

## ThetaData importer

| Environment variable | Default | Constraint or purpose |
| --- | --- | --- |
| `RESEARCH_THETADATA_BASE_URL` | `http://127.0.0.1:25503/v3` | Theta Terminal v3 base URL. |
| `RESEARCH_THETADATA_RAW_DIRECTORY` | `./data/raw/thetadata` | Optional raw archives. |
| `RESEARCH_THETADATA_DEFAULT_UNDERLYING` | `XSP` | Used when an import omits the root. |
| `RESEARCH_THETADATA_MINIMUM_DTE` | `0` | Tracking range lower bound. |
| `RESEARCH_THETADATA_MAXIMUM_DTE` | `4` | Tracking range upper bound. |
| `RESEARCH_THETADATA_STRIKE_RANGE` | `100` | Request default; request values must be 1-500. |
| `RESEARCH_THETADATA_RIGHT` | `put` | Default option right when the import body omits `right`. |
| `RESEARCH_THETADATA_HISTORICAL_INTERVAL` | `5m` | Stored sampling interval. |
| `RESEARCH_THETADATA_HISTORICAL_START_TIME` | `09:30:00` | Session start. |
| `RESEARCH_THETADATA_HISTORICAL_END_TIME` | `16:00:00` | Session end. |
| `RESEARCH_THETADATA_MAXIMUM_IMPORT_CALENDAR_DAYS` | `3660` | Per-request range ceiling. |
| `THETADATA_MAX_CONCURRENT_REQUESTS` | `4` | Parallel provider calls; valid 1-16. |
| `THETADATA_DATABASE_BATCH_SIZE` | `2000` | Insert batch; valid 1-10,000. |
| `THETADATA_ARCHIVE_RAW_RESPONSES` | `false` | Save raw provider responses. |
| `RESEARCH_THETADATA_CONNECT_TIMEOUT` | `PT3S` | Local terminal connection timeout. |
| `RESEARCH_THETADATA_REQUEST_TIMEOUT` | `PT90S` | Provider request timeout. |

Increasing concurrency can improve downloads but also increases provider load,
memory use and the chance of throttling. Raw archiving can consume much more
space than the compact SQLite representation.

## Backtest risk and dataset defaults

| Environment variable | Default |
| --- | ---: |
| `OPTIONS_BACKTESTER_RISK_MAX_RISK_PER_TRADE_PERCENT` | `0.50` |
| `OPTIONS_BACKTESTER_RISK_MAX_DAILY_LOSS_PERCENT` | `1.00` |
| `OPTIONS_BACKTESTER_RISK_MAX_MONTHLY_LOSS_PERCENT` | `3.00` |
| `OPTIONS_BACKTESTER_RISK_MINIMUM_AVAILABLE_FUNDS_PERCENT` | `40.00` |
| `OPTIONS_BACKTESTER_RISK_MAX_AVAILABLE_FUNDS_PER_TRADE_PERCENT` | `10.00` |
| `OPTIONS_BACKTESTER_RISK_MAXIMUM_CONTRACTS` | `10` |
| `OPTIONS_BACKTESTER_DATASET_DEFAULT_UNDERLYING` | `XSP` |
| `OPTIONS_BACKTESTER_DATASET_MINIMUM_CANDIDATE_DELTA` | `0.055` |
| `OPTIONS_BACKTESTER_DATASET_MAXIMUM_CANDIDATE_DELTA` | `0.075` |

Request fields override per-trade risk, available-funds and contract limits
where exposed. Daily/monthly loss and minimum available-funds defaults are part
of the shared risk policy used by ERN modes. The WealthyOption (WO) replication
deliberately bypasses those filters as documented in its methodology.

## Safe configuration practice

- Keep credentials outside `application.yml` and outside Git.
- Prefer environment variables for machine-specific paths and tuning.
- Record non-default variables with any published backtest.
- Changing interval, DTE, times, strike range or right changes the ThetaData
  import signature; previously completed days with another signature are not
  treated as equivalent.
- Historical puts and calls are stored in separate SQLite tables. A request's
  `right` field can select either without restarting the application or
  changing this default.


---

[📡 free trading signals — daily picks](https://194-242-56-10.sslip.io/m/gh)
