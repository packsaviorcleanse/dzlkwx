# Technical documentation

This section explains how to reproduce the repository's backtests, from local
setup and market-data import to API execution and output interpretation.

## Reproduction workflow

1. [Quickstart](guides/quickstart.md): the shortest end-to-end path.
2. [Theta Terminal](guides/theta-terminal.md): optional provider integration used by
   the included implementation.
3. [Importing data](guides/importing-data.md): official Cboe VIX, persisted Cboe
   sessions and ThetaData option history.
4. [Running backtests](guides/running-backtests.md): requests, progress and errors.

## Technical reference

- [HTTP API](reference/api.md): endpoints, request fields, defaults and error responses.
- [Configuration](reference/configuration.md): application properties and environment
  variables.
- [Backtest output](reference/backtest-output.md): diagnostics, metrics, trades, equity
  curve and warnings.

For model rules, tested requests and published results, use the
[research documentation](../research/README.md).
