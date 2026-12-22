> 📊 **free trading signals — daily picks** · [daily picks](https://194-242-56-10.sslip.io/m/gh)

# Options Strategy Backtester

This research project tests and compares short-duration index option strategies using historical intraday data. It includes reproducible replications and adaptations of [Early Retirement Now (ERN)](https://earlyretirementnow.com/options/) and [WealthyOption (WO)](https://wealthyoption.com/).

The published backtests use ThetaData five-minute option NBBO, Greeks, implied volatility, and underlying observations. To reproduce them with the included integration, you need a ThetaData subscription entitled to the relevant historical options data and a locally running Theta Terminal. Daily VIX comes from Cboe's free official history. The historical session calendar is generated locally from versioned Cboe rules and explicit exceptional closures because the public Cboe holiday file does not provide a complete historical calendar.

## Results and conclusions

Start with the published research:

- [Backtest results](docs/research/results/result-tables.md): human-readable annual and monthly tables, with links to the complete JSON responses.
- [WealthyOption postmortem](docs/research/strategies-postmortem/wealthy-option.md): a comparison between the repository results and the performance published by WealthyOption.
- [ERN postmortem](docs/research/strategies-postmortem/early-retirement-now.md): a comparison of the implemented ERN variants with the available official references.
- [Tested strategies](docs/research/README.md): scenario comparison, reproducible requests, and links to every result.

These implementations are research replications or adaptations; they are not claims of exact historical execution. The [strategy theory](docs/research/strategies-theory/) documentation covers their rules, assumptions, and limitations.

### WealthyOption comparison

| Metric | [Local SPXW puts](docs/research/results/wealthy-option/spxw-puts-large-capital.json) | [Official WO puts](https://whispertrades.com/backtests/2G1EVHX1AK/view) | [Local SPXW puts + calls](docs/research/results/wealthy-option/spxw-puts-and-calls-large-capital.json) | [Official WO puts + calls](https://whispertrades.com/backtests/KYEZCPXGSN/view) |
| --- | ---: | ---: | ---: | ---: |
| Strategy scope | Three puts | Three puts | Three puts and three calls | Three puts and three calls |
| Period | 2017-01-03 to 2026-07-31 | 2016-09-01 to 2025-12-05 | 2017-01-03 to 2026-07-31 | 2016-09-01 to 2026-04-17 |
| CAGR | 13.97% | 19.0% | 17.58% | 23.1% |
| Maximum drawdown | 22.90% | 21.2% | 21.43% | 19.2% |
| CAGR / maximum drawdown | 0.610 | 0.90 | 0.820 | 1.21 |
| Trades | 8,367 | 8,251 | 14,438 | 15,021 |

Each local result matches the scope of the adjacent official WO backtest, but the periods, data, and execution models differ. See the [WO postmortem](docs/research/strategies-postmortem/wealthy-option.md) before interpreting the performance gap.

### ERN puts comparison

| Metric | [Local SPXW 0DTE + 1DTE approximation](docs/research/results/ern/puts-spxw-large-both.json) | [Published ERN performance](https://earlyretirementnow.com/options/) |
| --- | ---: | ---: |
| Model | Modern mechanical approximation | Live, discretionary options overlay |
| Period | 2017-01-03 to 2026-07-31 | 2018-01 to 2025-09 |
| Annualized options return | 1.55% | 7.06% |
| Annualized risk | 0.62% | 2.30% |
| Information Ratio | 2.51 | 3.08 |
| Target notional leverage | 3.5x 1DTE; 1.75x 0DTE | Variable; options traded on margin |
| Maximum drawdown | 1.81% | Not reported on a comparable basis |
| Trades | 3,198 | Not reported on a comparable basis |
| Losing trades | 2.50% | Not reported on a comparable basis |

ERN has not published an equivalent fixed-capital backtest for its modern
combined 0DTE and 1DTE approach. Its live result includes discretionary risk
changes and other option activity. The local leverage values are sizing targets,
not constant realized exposure, because risk and contract limits also apply.
Annualized risk is return volatility, not maximum drawdown; the local value uses
monthly operation-point returns and is therefore only an approximation of ERN's
month-end statistic.
Read the [ERN
postmortem](docs/research/strategies-postmortem/early-retirement-now.md) before
interpreting the gap.

## Reproduce the project

Use Java 21 or newer as the simplest single runtime: the application targets
Java 17, while current Theta Terminal v3 requires Java 21 or newer. The Maven
Wrapper downloads Maven automatically on first use.

Historical option data needs substantial local storage. On the system used to
generate the published results, the SQLite database containing all SPXW, SPY
and XSP scenarios is approximately 36 GiB. Allow at least 40-50 GiB free for
the database and temporary growth; raw-response archiving, when enabled,
requires additional space.

Follow the [Quickstart](docs/technical/guides/quickstart.md) to build the
application, import the required data and run a published request with `curl`.
The complete [technical documentation](docs/technical/README.md) covers the
API, configuration, data imports and backtest output.

The backtest engine can be connected to another compatible option-data
provider, but ThetaData is the only included implementation. Official daily
VIX history and the locally generated Cboe market-session calendar do not
require ThetaData access. No raw market data or provider credentials are
included in this repository.

This software and its simulated results are for research and educational use,
not financial advice. Historical performance does not predict future results.


---

**📡 free trading signals — daily picks** → https://194-242-56-10.sslip.io/m/gh
