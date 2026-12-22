package com.optionsbacktester;

import com.optionsbacktester.research.ResearchStorageService;
import com.optionsbacktester.research.thetadata.ThetaDataProperties;
import com.optionsbacktester.research.thetadata.ThetaHistoricalRepository;
import com.optionsbacktester.research.thetadata.ThetaOptionRight;
import com.optionsbacktester.research.thetadata.ThetaOptionSnapshot;
import com.optionsbacktester.research.calendar.CboeOptionSession;
import com.optionsbacktester.research.calendar.CboeSessionRepository;
import com.optionsbacktester.research.calendar.CboeSessionStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:file:research-test?mode=memory&cache=shared",
        "spring.datasource.hikari.maximum-pool-size=1"
})
class OptionsResearchApplicationTests {

    @Autowired
    private ResearchStorageService storage;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ThetaDataProperties thetaData;

    @Autowired
    private ThetaHistoricalRepository thetaRepository;

    @Autowired
    private CboeSessionRepository sessions;

    @Test
    void contextLoads() {
    }

    @Test
    void historicalDatabaseSchemaIsInitialized() {
        org.assertj.core.api.Assertions.assertThat(
                storage.status().database().path()
        ).endsWith("historical.db");
        org.assertj.core.api.Assertions.assertThat(
                storage.status().optionData().granularity()
        ).isEqualTo("FIVE_MINUTES");
        org.assertj.core.api.Assertions.assertThat(
                storage.status().optionData().provider()
        ).isEqualTo("THETADATA");
        org.assertj.core.api.Assertions.assertThat(
                storage.status().sessionData().product()
        ).isEqualTo("SPXW_XSP");
        org.assertj.core.api.Assertions.assertThat(
                thetaData.maximumImportCalendarDays()
        ).isEqualTo(3660);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sqlite_master
                WHERE type = 'table' AND name = 'historical_option_quote'
                """, Integer.class)).isZero();
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sqlite_master
                WHERE type = 'table' AND name = 'historical_chain_coverage'
                """, Integer.class)).isZero();
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sqlite_master
                WHERE type = 'table' AND name = 'historical_index_price'
                """, Integer.class)).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sqlite_master
                WHERE type = 'table' AND name = 'theta_snapshot_run'
                """, Integer.class)).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sqlite_master
                WHERE type = 'table' AND name = 'theta_option_snapshot'
                """, Integer.class)).isZero();
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sqlite_master
                WHERE type = 'table' AND name = 'theta_put_snapshot'
                """, Integer.class)).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sqlite_master
                WHERE type = 'table' AND name = 'theta_call_snapshot'
                """, Integer.class)).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sqlite_master
                WHERE type = 'table' AND name = 'cboe_option_session'
                """, Integer.class)).isEqualTo(1);
    }

    @Test
    void putAndCallImportsUseIndependentTables() {
        jdbc.update("DELETE FROM theta_put_snapshot");
        jdbc.update("DELETE FROM theta_call_snapshot");
        Instant timestamp = Instant.parse("2026-07-31T14:30:00Z");
        ThetaOptionSnapshot put = snapshot(timestamp, "PUT", 6200, -0.06);
        ThetaOptionSnapshot call = snapshot(timestamp, "CALL", 6500, 0.06);

        thetaRepository.insertHistorical(List.of(put), 100,
                ThetaOptionRight.PUT);
        thetaRepository.insertHistorical(List.of(call), 100,
                ThetaOptionRight.CALL);
        thetaRepository.deleteRange("SPXW", timestamp, timestamp,
                ThetaOptionRight.CALL);

        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM theta_put_snapshot", Integer.class))
                .isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM theta_call_snapshot", Integer.class))
                .isZero();
    }

    private ThetaOptionSnapshot snapshot(
            Instant timestamp,
            String right,
            double strike,
            double delta
    ) {
        return new ThetaOptionSnapshot(
                "SPXW", timestamp, LocalDate.of(2026, 7, 31), right,
                strike, 1.0, 1.1, delta, -0.1, 0.2, 0.01, 0.2,
                null, timestamp, 6350.0);
    }

    @Test
    void storageEstimatesRowsFromTheLatestCompletedImportPerDay() {
        jdbc.update("DELETE FROM theta_snapshot_run");
        insertCompletedRun("XSP", "2026-07-31", 100,
                "2026-08-01T10:00:00Z", "PUT");
        insertCompletedRun("XSP", "2026-07-31", 110,
                "2026-08-01T11:00:00Z", "PUT");
        insertCompletedRun("XSP", "2026-07-31", 30,
                "2026-08-01T11:30:00Z", "CALL");
        insertCompletedRun("XSP", "2026-08-01", 120,
                "2026-08-02T10:00:00Z", "PUT");

        var optionData = storage.status().optionData();

        org.assertj.core.api.Assertions.assertThat(
                optionData.estimatedStoredRows()).isEqualTo(260);
        org.assertj.core.api.Assertions.assertThat(
                optionData.imports().coveredUnderlyingDays()).isEqualTo(2);
        org.assertj.core.api.Assertions.assertThat(optionData.underlyings())
                .singleElement()
                .satisfies(coverage -> {
                    org.assertj.core.api.Assertions.assertThat(
                            coverage.estimatedStoredRows()).isEqualTo(260);
                    org.assertj.core.api.Assertions.assertThat(
                            coverage.coveredTradingDays()).isEqualTo(2);
                });
    }

    @Test
    void storesCalendarImportTimestampAsIso8601() {
        jdbc.update("DELETE FROM cboe_option_session");
        Instant importedAt = Instant.parse("2026-08-08T10:15:30Z");
        sessions.saveAll(List.of(new CboeOptionSession(
                        LocalDate.of(2026, 8, 7),
                        CboeSessionStatus.OPEN,
                        LocalTime.of(9, 30),
                        LocalTime.of(16, 0))),
                "TEST", "TEST", "TEST", importedAt);

        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT imported_at FROM cboe_option_session
                WHERE product = 'SPXW_XSP' AND session_date = '2026-08-07'
                """, String.class)).isEqualTo(importedAt.toString());
    }

    private void insertCompletedRun(
            String underlying,
            String tradingDate,
            int rows,
            String completedAt,
            String right
    ) {
        jdbc.update("""
                INSERT INTO theta_snapshot_run (
                    provider, underlying, status, rows_imported,
                    source_endpoint, mode, trading_date, started_at,
                    completed_at, option_right
                ) VALUES (
                    'THETADATA', ?, 'COMPLETED', ?, '/history',
                    'HISTORICAL', ?, ?, ?, ?
                )
                """, underlying, rows, tradingDate,
                Instant.parse(completedAt).minusSeconds(1).toString(),
                completedAt, right);
    }
}
