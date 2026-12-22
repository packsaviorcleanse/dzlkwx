// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Applies metadata-only upgrades to locally persisted research databases. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class HistoricalDatabaseSchemaMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(
            HistoricalDatabaseSchemaMigration.class);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public HistoricalDatabaseSchemaMigration(
            JdbcTemplate jdbc,
            TransactionTemplate transactions
    ) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        transactions.executeWithoutResult(status -> migrate());
    }

    void migrate() {
        dropReadableViews();
        migrateLegacyOptionTable();
        addOptionRightToRunHistory();
        dropObsoleteTables();
        recreateRunHistoryIndex();
        createReadableViews();
    }

    private void migrateLegacyOptionTable() {
        if (!tableExists("theta_option_snapshot")) {
            return;
        }
        boolean legacyHasRows = tableHasRows("theta_option_snapshot");
        boolean putHasRows = tableExists("theta_put_snapshot")
                && tableHasRows("theta_put_snapshot");
        if (legacyHasRows && putHasRows) {
            throw new IllegalStateException(
                    "Both theta_option_snapshot and theta_put_snapshot "
                            + "contain rows; refusing an ambiguous migration");
        }
        if (legacyHasRows) {
            jdbc.execute("DROP TABLE IF EXISTS theta_put_snapshot");
            jdbc.execute("ALTER TABLE theta_option_snapshot "
                    + "RENAME TO theta_put_snapshot");
            log.info("Renamed legacy theta_option_snapshot to "
                    + "theta_put_snapshot without copying option rows");
        } else {
            jdbc.execute("DROP TABLE theta_option_snapshot");
        }
    }

    private void addOptionRightToRunHistory() {
        if (!columnExists("theta_snapshot_run", "option_right")) {
            jdbc.execute("ALTER TABLE theta_snapshot_run "
                    + "ADD COLUMN option_right TEXT");
        }
        jdbc.update("""
                UPDATE theta_snapshot_run
                SET option_right = CASE
                    WHEN lower(request_signature) LIKE '%|call' THEN 'CALL'
                    ELSE 'PUT'
                END
                WHERE option_right IS NULL OR option_right = ''
                """);
    }

    private void dropObsoleteTables() {
        dropObsoleteTable("historical_option_quote");
        dropObsoleteTable("historical_chain_coverage");
        dropObsoleteTable("market_data_import");
    }

    private void dropObsoleteTable(String table) {
        if (!tableExists(table)) {
            return;
        }
        if (tableHasRows(table)) {
            throw new IllegalStateException(
                    "Obsolete table " + table
                            + " still contains rows; refusing to delete it");
        }
        jdbc.execute("DROP TABLE " + table);
    }

    private void recreateRunHistoryIndex() {
        jdbc.execute("DROP INDEX IF EXISTS idx_theta_run_history");
        jdbc.execute("""
                CREATE INDEX idx_theta_run_history
                ON theta_snapshot_run (
                    provider, underlying, option_right, mode, trading_date,
                    request_signature, status
                )
                """);
    }

    private void dropReadableViews() {
        jdbc.execute("DROP VIEW IF EXISTS theta_option_snapshot_readable");
        jdbc.execute("DROP VIEW IF EXISTS theta_put_snapshot_readable");
        jdbc.execute("DROP VIEW IF EXISTS theta_call_snapshot_readable");
    }

    private void createReadableViews() {
        jdbc.execute(readableViewSql(
                "theta_put_snapshot_readable", "theta_put_snapshot",
                "PUT"));
        jdbc.execute(readableViewSql(
                "theta_call_snapshot_readable", "theta_call_snapshot",
                "CALL"));
        jdbc.execute("""
                CREATE VIEW theta_option_snapshot_readable AS
                SELECT * FROM theta_put_snapshot_readable
                UNION ALL
                SELECT * FROM theta_call_snapshot_readable
                """);
    }

    private String readableViewSql(
            String view,
            String table,
            String right
    ) {
        return """
                CREATE VIEW %s AS
                SELECT
                    underlying,
                    strftime('%%Y-%%m-%%dT%%H:%%M:%%SZ', quote_timestamp,
                             'unixepoch') AS quote_timestamp,
                    date(expiration * 86400, 'unixepoch') AS expiration,
                    '%s' AS option_type,
                    strike, bid, ask, delta, theta, vega, rho,
                    implied_volatility, iv_error,
                    CASE WHEN underlying_timestamp IS NULL THEN NULL
                        ELSE strftime('%%Y-%%m-%%dT%%H:%%M:%%SZ',
                                      underlying_timestamp, 'unixepoch')
                    END AS underlying_timestamp,
                    underlying_price
                FROM %s
                """.formatted(view, right, table);
    }

    private boolean tableExists(String table) {
        Integer exists = jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM sqlite_master
                    WHERE type = 'table' AND name = ?
                )
                """, Integer.class, table);
        return exists != null && exists == 1;
    }

    private boolean tableHasRows(String table) {
        Integer exists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM " + table + " LIMIT 1)",
                Integer.class);
        return exists != null && exists == 1;
    }

    private boolean columnExists(String table, String column) {
        return jdbc.queryForList("PRAGMA table_info(" + table + ")")
                .stream()
                .anyMatch(row -> column.equals(row.get("name")));
    }
}
