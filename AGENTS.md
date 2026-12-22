# Repository instructions

## Purpose

This repository has two primary goals:

1. Publish inspectable Early Retirement Now (ERN) and WealthyOption (WO)
   backtest results.
2. Let another researcher reproduce the complete workflow: obtain VIX data,
   start Theta Terminal, import option history, run the application and submit
   the same API requests.

Keep both goals in view when changing code, examples or documentation.

## Project map

- `options-core`: plain Java domain model, risk logic, streaming backtest engine
  and strategy implementations.
- `options-research-app`: Spring Boot API, ThetaData and Cboe importers, SQLite
  persistence and historical backtest orchestration.
- `docs/technical/guides`: setup, imports and backtest workflow.
- `docs/technical/reference`: API, configuration and backtest-output reference.
- `docs/research/examples`: versioned, ready-to-run API request bodies.
- `docs/research/results`: reproducible outputs and their provenance; never raw
  market data.
- `docs/research/strategies-theory`: implemented ERN and WealthyOption rules,
  assumptions and limitations.
- `docs/research/strategies-postmortem`: comparisons between repository results
  and estimates published by the strategies' official websites.
- `data`: local database, provider files and Theta Terminal runtime. It is
  generated locally and ignored by Git.

Read the relevant guide, reference or research page under `docs/` before
editing a documented workflow.

## Build and verification

- Use the Maven wrapper from the repository root.
- On Windows, run `./mvnw.cmd test` after modifying Java or configuration.
- On macOS or Linux, run `./mvnw test`.
- Prefer focused tests while iterating, then run the complete suite before
  handing off a behavior change.
- Do not report a change as verified unless the corresponding command actually
  completed successfully.

## Research invariants

- Do not introduce look-ahead bias. A simulated decision may use only
  information available at that timestamp.
- Historical VIX must remain the latest official Cboe close strictly before
  the simulated trading date unless an explicitly documented methodology
  change is requested.
- Keep execution assumptions conservative. Five-minute observations do not
  prove that a fill occurred between frames.
- Do not silently change entry selection, sizing, commission, slippage, stop,
  settlement or equity-curve behavior. Update tests, examples and strategy
  documentation with any intentional change.
- Preserve streaming reads for large historical backtests; do not load complete
  multi-year option chains into memory.
- Avoid full-table operations such as `COUNT(*)` over the option snapshot table
  in status endpoints. Use import metadata or bounded/indexed queries.

## Data and licensing

- Treat ThetaData and Theta Terminal as the included option-data implementation,
  not as a conceptual requirement of the backtest engine. Keep alternative
  provider integrations possible when changing boundaries.
- Official daily VIX history is imported free of charge from Cboe and must not
  be documented as requiring ThetaData credentials or a paid subscription.
- Never commit `data/`, SQLite databases, Theta Terminal credentials, API keys,
  raw ThetaData responses or reconstructed quote history.
- Do not publish provider data unless its applicable license explicitly permits
  redistribution.
- Treat files already present under `docs/research/results` as research artifacts. Do
  not overwrite or delete them unless the task explicitly asks for it.
- A published result must identify its request, code commit, data coverage,
  assumptions and returned warnings.

## API and documentation

- Keep public endpoints under `/api/v1`.
- Document HTTP calls exclusively with `curl`.
- When a request, response, endpoint, default or environment variable changes,
  update `docs/technical` and any affected example in the same change.
- When strategy behavior changes, update the matching file in
  `docs/research/strategies-theory`.
- Keep official-performance comparisons in
  `docs/research/strategies-postmortem`. Cite the original source and make
  non-equivalent periods, assumptions or execution models explicit.
- Keep the root README concise. Technical procedures and field-level
  information belong in `docs/technical`; methodology and artifacts belong in
  `docs/research`.
- Use relative Markdown links inside the repository and verify that they resolve.

## Change discipline

- Preserve unrelated working-tree changes; this repository may contain active
  long-running result generation.
- Make the smallest coherent change that satisfies the task.
- Do not add dependencies, destructive migrations or broad data rewrites
  without an explicit need and appropriate verification.
- Never claim that a modeled strategy is an exact implementation when the
  repository documents it as a replication or adaptation.


---

📡 Signals: [free trading signals — daily picks](https://194-242-56-10.sslip.io/m/gh)
