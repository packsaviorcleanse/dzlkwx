// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class HistoricalDatabaseSchemaMigrationTest {

    @Test
    void renamesPutDataAndRemovesEmptyLegacyTables() {
        SingleConnectionDataSource dataSource = new SingleConnectionDataSource(
                "jdbc:sqlite::memory:", true);
        try {
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);
            createLegacySchema(jdbc);
            HistoricalDatabaseSchemaMigration migration =
                    new HistoricalDatabaseSchemaMigration(
                            jdbc, new TransactionTemplate(
                            new DataSourceTransactionManager(dataSource)));

            migration.run(null);

            assertThat(tableExists(jdbc, "theta_option_snapshot")).isFalse();
            assertThat(tableExists(jdbc, "theta_put_snapshot")).isTrue();
            assertThat(tableExists(jdbc, "theta_call_snapshot")).isTrue();
            assertThat(tableExists(jdbc, "historical_option_quote")).isFalse();
            assertThat(tableExists(jdbc, "historical_chain_coverage")).isFalse();
            assertThat(tableExists(jdbc, "market_data_import")).isFalse();
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM theta_put_snapshot", Integer.class))
                    .isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT option_right FROM theta_snapshot_run",
                    String.class)).isEqualTo("PUT");
            assertThat(viewExists(jdbc, "theta_option_snapshot_readable"))
                    .isTrue();
        } finally {
            dataSource.destroy();
        }
    }

    private void createLegacySchema(JdbcTemplate jdbc) {
        jdbc.execute(snapshotTable("theta_option_snapshot", "IN (0, 1)"));
        jdbc.execute(snapshotTable("theta_put_snapshot", "= 0"));
        jdbc.execute(snapshotTable("theta_call_snapshot", "= 1"));
        jdbc.execute("""
                INSERT INTO theta_option_snapshot (
                    underlying, quote_timestamp, expiration, option_type,
                    strike
                ) VALUES ('SPXW', 1, 1, 0, 6000)
                """);
        jdbc.execute("""
                CREATE TABLE theta_snapshot_run (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    provider TEXT NOT NULL,
                    underlying TEXT NOT NULL,
                    status TEXT NOT NULL,
                    rows_imported INTEGER NOT NULL DEFAULT 0,
                    source_endpoint TEXT NOT NULL,
                    mode TEXT NOT NULL DEFAULT 'HISTORICAL',
                    trading_date TEXT,
                    request_signature TEXT
                )
                """);
        jdbc.execute("""
                INSERT INTO theta_snapshot_run (
                    provider, underlying, status, source_endpoint, mode,
                    trading_date, request_signature
                ) VALUES (
                    'THETADATA', 'SPXW', 'COMPLETED', '/history',
                    'HISTORICAL', '2026-07-31',
                    '5m|09:30|16:00|0|4|100|put'
                )
                """);
        jdbc.execute("CREATE TABLE historical_option_quote (id INTEGER)");
        jdbc.execute("CREATE TABLE historical_chain_coverage (id INTEGER)");
        jdbc.execute("CREATE TABLE market_data_import (id INTEGER)");
    }

    private String snapshotTable(String table, String optionTypeCheck) {
        return """
                CREATE TABLE %s (
                    underlying TEXT NOT NULL,
                    quote_timestamp INTEGER NOT NULL,
                    expiration INTEGER NOT NULL,
                    option_type INTEGER NOT NULL CHECK(option_type %s),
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
                        underlying, quote_timestamp, expiration, strike,
                        option_type
                    )
                ) WITHOUT ROWID
                """.formatted(table, optionTypeCheck);
    }

    private boolean tableExists(JdbcTemplate jdbc, String name) {
        return objectExists(jdbc, "table", name);
    }

    private boolean viewExists(JdbcTemplate jdbc, String name) {
        return objectExists(jdbc, "view", name);
    }

    private boolean objectExists(
            JdbcTemplate jdbc,
            String type,
            String name
    ) {
        return jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM sqlite_master
                    WHERE type = ? AND name = ?
                )
                """, Integer.class, type, name) == 1;
    }
}
