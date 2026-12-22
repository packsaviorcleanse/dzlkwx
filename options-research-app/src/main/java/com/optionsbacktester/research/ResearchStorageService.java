// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@Service
public class ResearchStorageService {

    private final JdbcTemplate jdbc;
    private final Path databasePath;

    public ResearchStorageService(
            JdbcTemplate jdbc,
            @Value("${research.database-path}") String databasePath
    ) {
        this.jdbc = jdbc;
        this.databasePath = Path.of(databasePath);
    }

    public ResearchStorageStatus status() {
        List<ResearchStorageStatus.UnderlyingCoverage> underlyings =
                underlyingCoverage();
        ThetaCoverage theta = summarize(underlyings);
        ImportRuns imports = importRuns();
        VixSummary vix = vixSummary();
        SessionSummary sessions = sessionSummary();

        return new ResearchStorageStatus(
                databaseStatus(),
                new ResearchStorageStatus.OptionDataStatus(
                        "THETADATA",
                        "FIVE_MINUTES",
                        theta.estimatedRows(),
                        theta.firstTradingDate(),
                        theta.lastTradingDate(),
                        theta.lastCompletedImportAt(),
                        new ResearchStorageStatus.ImportRunStatus(
                                theta.coveredUnderlyingDays(),
                                imports.failed(),
                                imports.running()
                        ),
                        underlyings
                ),
                new ResearchStorageStatus.VixDataStatus(
                        "CBOE",
                        "VIX",
                        "DAILY_OHLC",
                        vix.prices(),
                        vix.firstDate(),
                        vix.lastDate()
                ),
                new ResearchStorageStatus.SessionDataStatus(
                        "CBOE", "SPXW_XSP", "DAILY_SESSION",
                        sessions.dates(), sessions.firstDate(),
                        sessions.lastDate(), sessions.ruleset(),
                        sessions.lastImportedAt()
                )
        );
    }

    private ResearchStorageStatus.DatabaseStatus databaseStatus() {
        boolean exists = Files.isRegularFile(databasePath);
        long size = 0;
        if (exists) {
            try {
                size = Files.size(databasePath);
            } catch (IOException exception) {
                throw new IllegalStateException(
                        "Could not read historical database size",
                        exception
                );
            }
        }
        return new ResearchStorageStatus.DatabaseStatus(
                databasePath.toString().replace('\\', '/'),
                exists,
                size,
                Math.round(size / 1_073_741_824.0 * 100.0) / 100.0
        );
    }

    private ImportRuns importRuns() {
        return jdbc.queryForObject("""
                SELECT
                    COALESCE(SUM(CASE WHEN status = 'FAILED'
                        THEN 1 ELSE 0 END), 0) AS failed,
                    COALESCE(SUM(CASE WHEN status = 'RUNNING'
                        THEN 1 ELSE 0 END), 0) AS running
                FROM theta_snapshot_run
                WHERE provider = 'THETADATA' AND mode = 'HISTORICAL'
                """, (result, row) -> new ImportRuns(
                result.getLong("failed"),
                result.getLong("running")
        ));
    }

    private List<ResearchStorageStatus.UnderlyingCoverage>
            underlyingCoverage() {
        return jdbc.query("""
                WITH latest_completed AS (
                    SELECT underlying, option_right, trading_date, rows_imported,
                           completed_at,
                           ROW_NUMBER() OVER (
                               PARTITION BY underlying, option_right, trading_date
                               ORDER BY completed_at DESC, id DESC
                           ) AS position
                    FROM theta_snapshot_run
                    WHERE provider = 'THETADATA'
                      AND mode = 'HISTORICAL'
                      AND status = 'COMPLETED'
                      AND trading_date IS NOT NULL
                )
                SELECT underlying,
                       COALESCE(SUM(rows_imported), 0) AS estimated_rows,
                       COUNT(DISTINCT trading_date) AS covered_trading_days,
                       MIN(trading_date) AS first_trading_date,
                       MAX(trading_date) AS last_trading_date,
                       MAX(completed_at) AS last_completed_at
                FROM latest_completed
                WHERE position = 1
                GROUP BY underlying
                ORDER BY underlying
                """, (result, row) ->
                new ResearchStorageStatus.UnderlyingCoverage(
                        result.getString("underlying"),
                        result.getLong("estimated_rows"),
                        result.getLong("covered_trading_days"),
                        result.getString("first_trading_date"),
                        result.getString("last_trading_date"),
                        result.getString("last_completed_at")
                ));
    }

    private ThetaCoverage summarize(
            List<ResearchStorageStatus.UnderlyingCoverage> underlyings
    ) {
        return new ThetaCoverage(
                underlyings.stream()
                        .mapToLong(ResearchStorageStatus.UnderlyingCoverage
                                ::coveredTradingDays)
                        .sum(),
                underlyings.stream()
                        .mapToLong(ResearchStorageStatus.UnderlyingCoverage
                                ::estimatedStoredRows)
                        .sum(),
                underlyings.stream()
                        .map(ResearchStorageStatus.UnderlyingCoverage
                                ::firstTradingDate)
                        .filter(value -> value != null)
                        .min(String::compareTo)
                        .orElse(null),
                underlyings.stream()
                        .map(ResearchStorageStatus.UnderlyingCoverage
                                ::lastTradingDate)
                        .filter(value -> value != null)
                        .max(String::compareTo)
                        .orElse(null),
                underlyings.stream()
                        .map(ResearchStorageStatus.UnderlyingCoverage
                                ::lastCompletedImportAt)
                        .filter(value -> value != null)
                        .max(String::compareTo)
                        .orElse(null)
        );
    }

    private VixSummary vixSummary() {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS prices,
                       MIN(price_date) AS first_date,
                       MAX(price_date) AS last_date
                FROM historical_index_price
                WHERE provider = 'CBOE' AND symbol = 'VIX'
                """, (result, row) -> new VixSummary(
                result.getLong("prices"),
                result.getString("first_date"),
                result.getString("last_date")
        ));
    }

    private SessionSummary sessionSummary() {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS dates,
                       MIN(session_date) AS first_date,
                       MAX(session_date) AS last_date,
                       MAX(ruleset) AS ruleset,
                       MAX(imported_at) AS last_imported_at
                FROM cboe_option_session
                WHERE product = 'SPXW_XSP'
                """, (result, row) -> new SessionSummary(
                result.getLong("dates"),
                result.getString("first_date"),
                result.getString("last_date"),
                result.getString("ruleset"),
                result.getString("last_imported_at")
        ));
    }

    private record ThetaCoverage(
            long coveredUnderlyingDays,
            long estimatedRows,
            String firstTradingDate,
            String lastTradingDate,
            String lastCompletedImportAt
    ) {
    }

    private record ImportRuns(long failed, long running) {
    }

    private record VixSummary(
            long prices,
            String firstDate,
            String lastDate
    ) {
    }

    private record SessionSummary(
            long dates,
            String firstDate,
            String lastDate,
            String ruleset,
            String lastImportedAt
    ) {
    }
}
