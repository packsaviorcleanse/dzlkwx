CREATE TABLE IF NOT EXISTS historical_index_price (
    provider TEXT NOT NULL,
    symbol TEXT NOT NULL,
    price_date TEXT NOT NULL,
    open REAL NOT NULL,
    high REAL NOT NULL,
    low REAL NOT NULL,
    close REAL NOT NULL,
    imported_at TEXT NOT NULL,
    PRIMARY KEY(provider, symbol, price_date)
);

CREATE INDEX IF NOT EXISTS idx_historical_index_price_backtest
ON historical_index_price (symbol, price_date);

CREATE TABLE IF NOT EXISTS cboe_option_session (
    product TEXT NOT NULL,
    session_date TEXT NOT NULL,
    status TEXT NOT NULL CHECK(status IN ('OPEN', 'EARLY_CLOSE', 'CLOSED')),
    open_time TEXT,
    close_time TEXT,
    ruleset TEXT NOT NULL,
    source_url TEXT NOT NULL,
    source_sha256 TEXT NOT NULL,
    imported_at TEXT NOT NULL,
    PRIMARY KEY(product, session_date)
);

CREATE INDEX IF NOT EXISTS idx_cboe_option_session_backtest
ON cboe_option_session (product, session_date, status);

CREATE TABLE IF NOT EXISTS theta_snapshot_run (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    provider TEXT NOT NULL,
    underlying TEXT NOT NULL,
    status TEXT NOT NULL,
    rows_imported INTEGER NOT NULL DEFAULT 0,
    source_endpoint TEXT NOT NULL,
    mode TEXT NOT NULL DEFAULT 'HISTORICAL',
    trading_date TEXT,
    interval_size TEXT,
    start_time TEXT,
    end_time TEXT,
    request_signature TEXT,
    option_right TEXT NOT NULL DEFAULT 'PUT'
        CHECK(option_right IN ('PUT', 'CALL')),
    raw_file_path TEXT,
    checksum TEXT,
    started_at TEXT NOT NULL,
    completed_at TEXT,
    error_message TEXT
);

CREATE INDEX IF NOT EXISTS idx_theta_run_history
ON theta_snapshot_run (
    provider, underlying, mode, trading_date, request_signature, status
);

CREATE TABLE IF NOT EXISTS theta_put_snapshot (
    underlying TEXT NOT NULL,
    quote_timestamp INTEGER NOT NULL,
    expiration INTEGER NOT NULL,
    option_type INTEGER NOT NULL CHECK(option_type = 0),
    strike REAL NOT NULL,
    bid REAL,
    ask REAL,
    delta REAL,
    theta REAL,
    vega REAL,
    rho REAL,
    implied_volatility REAL,
    iv_error TEXT,
    underlying_timestamp INTEGER,
    underlying_price REAL,
    PRIMARY KEY (
        underlying, quote_timestamp, expiration, strike, option_type
    )
) WITHOUT ROWID;

CREATE TABLE IF NOT EXISTS theta_call_snapshot (
    underlying TEXT NOT NULL,
    quote_timestamp INTEGER NOT NULL,
    expiration INTEGER NOT NULL,
    option_type INTEGER NOT NULL CHECK(option_type = 1),
    strike REAL NOT NULL,
    bid REAL,
    ask REAL,
    delta REAL,
    theta REAL,
    vega REAL,
    rho REAL,
    implied_volatility REAL,
    iv_error TEXT,
    underlying_timestamp INTEGER,
    underlying_price REAL,
    PRIMARY KEY (
        underlying, quote_timestamp, expiration, strike, option_type
    )
) WITHOUT ROWID;

CREATE VIEW IF NOT EXISTS theta_put_snapshot_readable AS
SELECT
    underlying,
    strftime(
        '%Y-%m-%dT%H:%M:%SZ', quote_timestamp, 'unixepoch'
    ) AS quote_timestamp,
    date(expiration * 86400, 'unixepoch') AS expiration,
    'PUT' AS option_type,
    strike,
    bid,
    ask,
    delta,
    theta,
    vega,
    rho,
    implied_volatility,
    iv_error,
    CASE WHEN underlying_timestamp IS NULL THEN NULL
        ELSE strftime(
            '%Y-%m-%dT%H:%M:%SZ', underlying_timestamp, 'unixepoch'
        )
    END AS underlying_timestamp,
    underlying_price
FROM theta_put_snapshot;

CREATE VIEW IF NOT EXISTS theta_call_snapshot_readable AS
SELECT
    underlying,
    strftime(
        '%Y-%m-%dT%H:%M:%SZ', quote_timestamp, 'unixepoch'
    ) AS quote_timestamp,
    date(expiration * 86400, 'unixepoch') AS expiration,
    'CALL' AS option_type,
    strike,
    bid,
    ask,
    delta,
    theta,
    vega,
    rho,
    implied_volatility,
    iv_error,
    CASE WHEN underlying_timestamp IS NULL THEN NULL
        ELSE strftime(
            '%Y-%m-%dT%H:%M:%SZ', underlying_timestamp, 'unixepoch'
        )
    END AS underlying_timestamp,
    underlying_price
FROM theta_call_snapshot;

CREATE VIEW IF NOT EXISTS theta_option_snapshot_readable AS
SELECT * FROM theta_put_snapshot_readable
UNION ALL
SELECT * FROM theta_call_snapshot_readable;
