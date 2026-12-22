// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.calendar;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.TreeMap;

@Repository
public class CboeSessionRepository {

    public static final String PRODUCT = "SPXW_XSP";

    private final JdbcTemplate jdbc;

    public CboeSessionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void saveAll(
            List<CboeOptionSession> sessions,
            String ruleset,
            String sourceUrl,
            String sha256,
            Instant importedAt
    ) {
        jdbc.batchUpdate("""
                INSERT INTO cboe_option_session (
                    product, session_date, status, open_time, close_time,
                    ruleset, source_url, source_sha256, imported_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(product, session_date) DO UPDATE SET
                    status = excluded.status,
                    open_time = excluded.open_time,
                    close_time = excluded.close_time,
                    ruleset = excluded.ruleset,
                    source_url = excluded.source_url,
                    source_sha256 = excluded.source_sha256,
                    imported_at = excluded.imported_at
                """, sessions, 500, (PreparedStatement statement,
                        CboeOptionSession session) -> {
            statement.setString(1, PRODUCT);
            statement.setString(2, session.date().toString());
            statement.setString(3, session.status().name());
            statement.setString(4, time(session.open()));
            statement.setString(5, time(session.close()));
            statement.setString(6, ruleset);
            statement.setString(7, sourceUrl);
            statement.setString(8, sha256);
            statement.setString(9, importedAt.toString());
        });
    }

    public CboeSessionSchedule loadRequired(
            LocalDate startDate,
            LocalDate endDate
    ) {
        LocalDate coverageStart = startDate.minusDays(7);
        LocalDate coverageEnd = endDate.plusDays(7);
        var values = new TreeMap<LocalDate, CboeOptionSession>();
        jdbc.query("""
                SELECT session_date, status, open_time, close_time
                FROM cboe_option_session
                WHERE product = ? AND session_date BETWEEN ? AND ?
                ORDER BY session_date
                """, result -> {
            LocalDate date = LocalDate.parse(result.getString("session_date"));
            values.put(date, new CboeOptionSession(
                    date,
                    CboeSessionStatus.valueOf(result.getString("status")),
                    parseTime(result.getString("open_time")),
                    parseTime(result.getString("close_time"))));
        }, PRODUCT, coverageStart.toString(), coverageEnd.toString());
        long expected = ChronoUnit.DAYS.between(coverageStart, coverageEnd) + 1;
        if (values.size() != expected) {
            throw new IllegalArgumentException(
                    "Cboe session calendar does not fully cover "
                            + coverageStart + " through " + coverageEnd
                            + "; call POST /api/v1/research/imports/cboe/sessions first");
        }
        return new CboeSessionSchedule(values);
    }

    public long count(LocalDate startDate, LocalDate endDate) {
        Long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM cboe_option_session
                WHERE product = ? AND session_date BETWEEN ? AND ?
                """, Long.class, PRODUCT, startDate.toString(), endDate.toString());
        return count == null ? 0 : count;
    }

    private static String time(LocalTime value) {
        return value == null ? null : value.toString();
    }

    private static LocalTime parseTime(String value) {
        return value == null ? null : LocalTime.parse(value);
    }
}
