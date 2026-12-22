// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.thetadata;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Repository
public class ThetaHistoricalRepository {

    private static final String PROVIDER = "THETADATA";

    private final JdbcTemplate jdbc;

    public ThetaHistoricalRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isHistoricalCompleted(
            String underlying,
            LocalDate tradingDate,
            String requestSignature,
            ThetaOptionRight right
    ) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM theta_snapshot_run
                WHERE provider = ? AND underlying = ?
                  AND option_right = ?
                  AND mode = 'HISTORICAL' AND trading_date = ?
                  AND request_signature = ? AND status = 'COMPLETED'
                """, Integer.class, PROVIDER, underlying,
                right.name(), tradingDate.toString(), requestSignature);
        return count != null && count > 0;
    }

    public long beginHistorical(
            String underlying,
            LocalDate tradingDate,
            String interval,
            LocalTime startTime,
            LocalTime endTime,
            String requestSignature,
            ThetaOptionRight right
    ) {
        jdbc.update("""
                INSERT INTO theta_snapshot_run (
                    provider, underlying, status, rows_imported,
                    source_endpoint, mode, trading_date, interval_size,
                    start_time, end_time, request_signature, option_right,
                    started_at
                ) VALUES (?, ?, 'RUNNING', 0, ?, 'HISTORICAL', ?, ?, ?, ?, ?, ?, ?)
                """, PROVIDER, underlying, ThetaDataClient.HISTORY_ENDPOINT,
                tradingDate.toString(), interval, startTime.toString(),
                endTime.toString(), requestSignature, right.name(),
                Instant.now().toString());
        Long id = jdbc.queryForObject(
                "SELECT last_insert_rowid()", Long.class);
        if (id == null) {
            throw new IllegalStateException(
                    "ThetaData historical run could not be created");
        }
        return id;
    }

    public void deleteRange(
            String underlying,
            Instant fromInclusive,
            Instant toInclusive,
            ThetaOptionRight right
    ) {
        jdbc.update("""
                DELETE FROM %s
                WHERE underlying = ?
                  AND quote_timestamp BETWEEN ? AND ?
                """.formatted(right.tableName()), underlying,
                fromInclusive.getEpochSecond(),
                toInclusive.getEpochSecond());
    }

    /**
     * Inserts a historical range after that range has been deleted in the
     * same transaction. Conflict handling is unnecessary here and would add
     * work to every row in a large import.
     */
    public void insertHistorical(
            List<ThetaOptionSnapshot> snapshots,
            int batchSize,
            ThetaOptionRight right
    ) {
        if (snapshots.isEmpty()) {
            return;
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be positive");
        }
        if (snapshots.stream().anyMatch(snapshot ->
                !right.name().equals(snapshot.optionType()))) {
            throw new IllegalArgumentException(
                    "Downloaded rows do not match requested "
                            + right.apiValue() + " option right");
        }
        jdbc.batchUpdate("""
                INSERT INTO %s (
                    underlying, quote_timestamp,
                    expiration, option_type, strike, bid, ask, delta, theta,
                    vega, rho, implied_volatility, iv_error,
                    underlying_timestamp, underlying_price
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.formatted(right.tableName()), snapshots, batchSize,
                (statement, row) -> bind(statement, row));
    }

    public void complete(
            long runId,
            int rows,
            String rawFilePath,
            String checksum
    ) {
        jdbc.update("""
                UPDATE theta_snapshot_run
                SET status = 'COMPLETED', rows_imported = ?,
                    raw_file_path = ?, checksum = ?, completed_at = ?,
                    error_message = NULL
                WHERE id = ?
                """, rows, rawFilePath, checksum,
                Instant.now().toString(), runId);
    }

    public void fail(long runId, String error) {
        String message = error == null ? "Unknown ThetaData error" : error;
        if (message.length() > 1000) {
            message = message.substring(0, 1000);
        }
        jdbc.update("""
                UPDATE theta_snapshot_run
                SET status = 'FAILED', completed_at = ?, error_message = ?
                WHERE id = ?
                """, Instant.now().toString(), message, runId);
    }

    /** Refreshes planner statistics when SQLite considers it useful. */
    public void optimizeQueryPlanner() {
        jdbc.execute("PRAGMA optimize");
    }

    private void bind(
            PreparedStatement statement,
            ThetaOptionSnapshot row
    ) throws SQLException {
        statement.setString(1, row.underlying());
        statement.setLong(2, row.quoteTimestamp().getEpochSecond());
        statement.setLong(3, row.expiration().toEpochDay());
        statement.setInt(4, optionTypeCode(row.optionType()));
        statement.setDouble(5, row.strike());
        setNullable(statement, 6, row.bid());
        setNullable(statement, 7, row.ask());
        setNullable(statement, 8, row.delta());
        setNullable(statement, 9, row.theta());
        setNullable(statement, 10, row.vega());
        setNullable(statement, 11, row.rho());
        setNullable(statement, 12, row.impliedVolatility());
        setNullable(statement, 13, row.ivError());
        setNullable(statement, 14, row.underlyingTimestamp() == null
                ? null : row.underlyingTimestamp().getEpochSecond());
        setNullable(statement, 15, row.underlyingPrice());
    }

    private int optionTypeCode(String optionType) {
        return switch (optionType) {
            case "PUT" -> 0;
            case "CALL" -> 1;
            default -> throw new IllegalArgumentException(
                    "Unsupported option type: " + optionType);
        };
    }

    private void setNullable(
            PreparedStatement statement,
            int index,
            Object value
    ) throws SQLException {
        statement.setObject(index, value);
    }
}
