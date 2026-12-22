// free signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.backtest;

import com.optionsbacktester.strategy.ErnPutMode;
import com.optionsbacktester.domain.MarketFrameMode;
import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.CboeSessionCalendar;
import com.optionsbacktester.research.calendar.CboeSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:file:historical-backtest-test?mode=memory&cache=shared",
        "spring.datasource.hikari.maximum-pool-size=1"
})
class HistoricalBacktestServiceTest {

    @Autowired
    private HistoricalBacktestService service;

    @Autowired
    private HistoricalBacktestDataRepository dataRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CboeSessionRepository sessionRepository;

    @BeforeEach
    void resetData() {
        jdbc.update("DELETE FROM theta_put_snapshot");
        jdbc.update("DELETE FROM theta_call_snapshot");
        jdbc.update("DELETE FROM theta_snapshot_run");
        jdbc.update("DELETE FROM historical_index_price");
        jdbc.update("DELETE FROM cboe_option_session");
        seedSessions(LocalDate.of(2024, 12, 20),
                LocalDate.of(2026, 8, 10));
    }

    @Test
    void exposesTheSupportedHistoricalStrategies() {
        assertThat(HistoricalBacktestStrategy.values()).containsExactly(
                HistoricalBacktestStrategy.WEALTHY_OPTION_PUTS_REPLICATION,
                HistoricalBacktestStrategy.WEALTHY_OPTION_CALLS_REPLICATION,
                HistoricalBacktestStrategy
                        .WEALTHY_OPTION_PUTS_AND_CALLS_REPLICATION,
                HistoricalBacktestStrategy.EARLY_RETIREMENT_NOW_PUTS_ONLY,
                HistoricalBacktestStrategy.EARLY_RETIREMENT_NOW_PUT_SPREAD
        );
    }

    @Test
    void runsTheErnDefinedRiskPutSpread() {
        LocalDate first = LocalDate.of(2026, 7, 20);
        LocalDate expiration = LocalDate.of(2026, 7, 21);
        insertVix(first.minusDays(1), "20");
        insertSpxwQuote(first, LocalTime.of(15, 30), expiration,
                "5800", "0.15", "0.20", "-0.0032", "6000");
        insertSpxwQuote(first, LocalTime.of(15, 30), expiration,
                "5775", "0.03", "0.05", "-0.0020", "6000");
        insertSpxwQuote(expiration, LocalTime.of(16, 0), expiration,
                "5800", "0.00", "0.00", "-0.0010", "6000");
        insertSpxwQuote(expiration, LocalTime.of(16, 0), expiration,
                "5775", "0.00", "0.00", "-0.0010", "6000");

        HistoricalBacktestResult result = service.run(
                new HistoricalBacktestRequest(
                        first, expiration, "SPXW",
                        HistoricalBacktestStrategy
                                .EARLY_RETIREMENT_NOW_PUT_SPREAD,
                        new BigDecimal("50000"), new BigDecimal("1.00"),
                        40,
                        5.0, 100.0, 1, null, null,
                        null, 0.0032, 0.01, 2.0, null)
        );

        assertThat(result.report().trades()).isEqualTo(1);
        assertThat(result.report().netPnl()).isEqualByComparingTo("8.00");
        assertThat(result.report().tradeLog().get(0).longContract())
                .isNotNull();
        assertThat(result.ernPutMode()).isEqualTo(ErnPutMode.ONE_DTE_ONLY);
        assertThat(result.ernSpreadWidthPoints())
                .isEqualByComparingTo("25");
        assertThat(result.ernMinimumNetCredit())
                .isEqualByComparingTo("0.10");
        assertThat(result.capitalRequirementModel()).isEqualTo(
                "DEFINED_RISK_SPREAD_MAXIMUM_LOSS");
        assertThat(result.nakedMarginStressPercent()).isNull();
        assertThat(result.report().warnings())
                .anyMatch(warning -> warning.contains("DEFINED-RISK"));
        assertThat(result.report().warnings())
                .anyMatch(warning -> warning.contains("combo-order NBBO"));
    }

    @Test
    void runsTheErnDefinedRiskPutSpreadForXsp() throws Exception {
        LocalDate first = LocalDate.of(2026, 7, 20);
        LocalDate expiration = LocalDate.of(2026, 7, 21);
        insertVix(first.minusDays(1), "20");
        long runId = insertThetaRun();
        insertThetaQuote(runId, first, LocalTime.of(15, 30), expiration,
                "580", "0.15", "0.20", "-0.0032");
        insertThetaQuote(runId, first, LocalTime.of(15, 30), expiration,
                "577.5", "0.03", "0.05", "-0.0020");
        insertThetaQuote(runId, expiration, LocalTime.of(16, 0), expiration,
                "580", "0.00", "0.00", "-0.0010");
        insertThetaQuote(runId, expiration, LocalTime.of(16, 0), expiration,
                "577.5", "0.00", "0.00", "-0.0010");

        HistoricalBacktestRequest request = objectMapper.readValue("""
                {
                  "startDate": "2026-07-20",
                  "endDate": "2026-07-21",
                  "underlying": "XSP",
                  "strategy": "EARLY_RETIREMENT_NOW_PUT_SPREAD",
                  "initialCapital": 50000,
                  "commissionPerContractPerLeg": 1.00,
                  "simulatedAvailableFundsPercent": 40,
                  "maxRiskPerTradePercent": 5,
                  "maxAvailableFundsPerTradePercent": 100,
                  "maximumContracts": 1,
                  "ernTargetPremium": 0.15,
                  "ernTargetDelta": 0.0032,
                  "ernMaximumDelta": 0.01,
                  "ernTargetIvToVixRatio": 2.0,
                  "ernSpreadWidthPoints": 2.5,
                  "ernMinimumNetCredit": 0.10,
                  "optionTickSize": 0.01
                }
                """, HistoricalBacktestRequest.class);

        HistoricalBacktestResult result = service.run(request);

        assertThat(result.underlying()).isEqualTo("XSP");
        assertThat(result.report().trades()).isEqualTo(1);
        assertThat(result.ernSpreadWidthPoints())
                .isEqualByComparingTo("2.5");
        assertThat(result.optionTickSize()).isEqualByComparingTo("0.01");
    }

    @Test
    void runsTheErnPutsOnlyApproximation() {
        LocalDate first = LocalDate.of(2026, 7, 20);
        LocalDate second = LocalDate.of(2026, 7, 21);
        LocalDate third = LocalDate.of(2026, 7, 22);
        insertVix(first.minusDays(1), "20");
        long runId = insertThetaRun();
        insertThetaQuote(runId, first, LocalTime.of(15, 30), second,
                "550", "0.15", "0.20", "-0.0032");
        insertThetaQuote(runId, second, LocalTime.of(16, 0), second,
                "550", "0.00", "0.00", "-0.0010");
        insertThetaQuote(runId, second, LocalTime.of(16, 0), third,
                "550", "0.15", "0.20", "-0.0032");
        insertThetaQuote(runId, third, LocalTime.of(16, 0), third,
                "550", "0.00", "0.00", "-0.0010");

        HistoricalBacktestResult result = service.run(
                new HistoricalBacktestRequest(
                        first,
                        third,
                        "XSP",
                        HistoricalBacktestStrategy.EARLY_RETIREMENT_NOW_PUTS_ONLY,
                        new BigDecimal("100000"),
                        new BigDecimal("1.00"),
                        100,
                        100.0,
                        100.0,
                        5,
                        20.0,
                        10.0,
                        null,
                        0.0032,
                        0.01,
                        2.0,
                        1.0
                )
        );

        assertThat(result.report().trades()).isEqualTo(2);
        assertThat(result.report().netPnl()).isEqualByComparingTo("28.00");
        assertThat(result.report().tradeLog())
                .allMatch(trade -> trade.longContract() == null);
        assertThat(result.report().equityCurve()).hasSize(3);
        assertThat(result.report().equityCurve().get(0)
                .lowestEquityDuringOperation()).isNull();
        assertThat(result.report().equityCurve().subList(1, 3))
                .allSatisfy(point -> {
                    assertThat(point.lowestEquityDuringOperation()).isNotNull();
                    assertThat(point.lowestEquityTimestamp()).isNotNull();
                    assertThat(point.lowestEquityDuringOperation())
                            .isLessThanOrEqualTo(point.equity());
                });
        assertThat(result.ernTargetPremium()).isEqualByComparingTo("0.015");
        assertThat(result.ernZeroDteTargetPremium())
                .isEqualByComparingTo("0.01");
        assertThat(result.ernPutMode()).isEqualTo(ErnPutMode.BOTH);
        assertThat(result.ernOneDteMinimumCredit())
                .isEqualByComparingTo("0");
        assertThat(result.ernZeroDteMinimumCredit())
                .isEqualByComparingTo("0");
        assertThat(result.ernOneDteStopLossPremiumMultiple()).isEqualTo(15.0);
        assertThat(result.ernZeroDteStopLossPremiumMultiple()).isEqualTo(15.0);
        assertThat(result.ernOneDteSafetyEnabled()).isFalse();
        assertThat(result.ernZeroDteSafetyEnabled()).isFalse();
        assertThat(result.capitalRequirementModel()).isEqualTo(
                "NOTIONAL_LEVERAGE_CAPPED_BY_REG_T_LIKE_MARGIN"
        );
        assertThat(result.report().warnings())
                .anyMatch(warning -> warning.contains("one same-day put"));
        assertThat(result.report().warnings())
                .anyMatch(warning -> warning.contains("stop-limit"));
        assertThat(result.report().warnings())
                .anyMatch(warning -> warning.contains("fixed per-contract"));
    }

    @Test
    void runsThreeSleeveWealthyOptionReplicationWithConfiguredDefaultUnderlying()
            throws Exception {
        LocalDate first = LocalDate.of(2026, 7, 20);
        LocalDate expiration = LocalDate.of(2026, 7, 21);
        insertVix(first.minusDays(1), "20");
        long runId = insertThetaRun();
        insertThetaQuote(runId, first, LocalTime.of(10, 0), expiration,
                "578", "0.50", "0.55", "-0.055");
        insertThetaQuote(runId, first, LocalTime.of(10, 0), expiration,
                "580", "0.60", "0.65", "-0.065");
        insertThetaQuote(runId, first, LocalTime.of(10, 0), expiration,
                "582", "0.70", "0.75", "-0.075");
        insertThetaQuote(runId, expiration, LocalTime.of(10, 0), expiration,
                "578", "0.10", "0.12", "-0.010");
        insertThetaQuote(runId, expiration, LocalTime.of(10, 0), expiration,
                "580", "0.12", "0.15", "-0.010");
        insertThetaQuote(runId, expiration, LocalTime.of(10, 0), expiration,
                "582", "0.15", "0.20", "-0.010");

        HistoricalBacktestRequest request = objectMapper.readValue("""
                {
                  "startDate": "2026-07-20",
                  "endDate": "2026-07-21",
                  "strategy": "WEALTHY_OPTION_PUTS_REPLICATION",
                  "initialCapital": 100000,
                  "commissionPerContractPerLeg": 0.25,
                  "simulatedAvailableFundsPercent": 100,
                  "woProfitTargetFillMode": "ASK_ONLY"
                }
                """, HistoricalBacktestRequest.class);
        HistoricalBacktestResult result = service.run(request);

        assertThat(result.zeroDteQuoteRows()).isEqualTo(3);
        assertThat(result.report().trades()).isEqualTo(3);
        assertThat(result.report().tradeLog())
                .extracting(trade -> trade.strategyId())
                .containsExactlyInAnyOrder(
                        "WEALTHY_OPTION_PUTS_REPLICATION_PUT_055",
                        "WEALTHY_OPTION_PUTS_REPLICATION_PUT_065",
                        "WEALTHY_OPTION_PUTS_REPLICATION_PUT_075");
        assertThat(result.capitalRequirementModel()).isEqualTo(
                "WEALTHY_OPTION_ASSUMED_20_PERCENT_BELOW_SHORT_STRIKE");
        assertThat(result.woMaximumDeltaDeviation()).isEqualTo(0.02);
        assertThat(result.woMaximumRelativeSpread()).isEqualTo(0.50);
        assertThat(result.woProfitTargetFillMode())
                .isEqualTo(com.optionsbacktester.strategy
                        .WoProfitTargetFillMode.ASK_ONLY);
        assertThat(result.woPositionMode()).isEqualTo(WoPositionMode.PUTS_ONLY);
        assertThat(result.woCallMaximumAbsoluteProfitTargetSpread()).isNull();
        assertThat(result.woCallAbsoluteSpreadQualifiedProfitTargetFills())
                .isNull();
        assertThat(result.woDeltaRejectedEntryFrames()).isZero();
        assertThat(result.woSpreadRejectedEntryFrames()).isZero();
        assertThat(result.woSpreadRejectedProfitTargetFrames()).isZero();
        assertThat(result.woAskOnlyRejectedInferredProfitTargetFrames())
                .isZero();
        assertThat(result.woExitOnlyRejectedProfitTargetFrames()).isZero();
        assertThat(result.woDirectAskProfitTargetFills()).isEqualTo(3);
        assertThat(result.woInferredProfitTargetFills()).isZero();
        assertThat(result.report().warnings())
                .anyMatch(warning -> warning.contains("three independent"));
        assertThat(result.report().warnings())
                .anyMatch(warning -> warning.contains("XSP does not exactly"));
        String json = objectMapper.writeValueAsString(result);
        assertThat(json)
                .contains("\"woMaximumDeltaDeviation\":0.02")
                .contains("\"woMaximumRelativeSpread\":0.5")
                .contains("\"woProfitTargetFillMode\":\"ASK_ONLY\"")
                .contains("\"woPositionMode\":\"PUTS_ONLY\"")
                .doesNotContain("\"ernTargetPremium\"")
                .doesNotContain("\"ernSpreadWidthPoints\"")
                .doesNotContain(":null");
        assertThat(json)
                .contains("\"lowestEquityDuringOperation\"")
                .contains("\"lowestEquityTimestamp\"");
    }

    @Test
    void runsWealthyOptionCallsWithoutPutHistory() throws Exception {
        LocalDate first = LocalDate.of(2026, 7, 20);
        LocalDate expiration = LocalDate.of(2026, 7, 21);
        insertVix(first.minusDays(1), "20");
        insertWoCallQuotes(first, expiration);

        HistoricalBacktestResult result = service.run(
                woRequest(first, expiration, "CALLS_ONLY"));

        assertThat(result.woPositionMode()).isEqualTo(WoPositionMode.CALLS_ONLY);
        assertThat(result.woCallMaximumAbsoluteProfitTargetSpread())
                .isEqualByComparingTo("0.10");
        assertThat(result.woCallAbsoluteSpreadQualifiedProfitTargetFills())
                .isZero();
        assertThat(result.optionQuoteRows()).isEqualTo(6);
        assertThat(result.report().trades()).isEqualTo(3);
        assertThat(result.report().tradeLog())
                .extracting(trade -> trade.strategyId())
                .containsExactlyInAnyOrder(
                        "WEALTHY_OPTION_CALLS_REPLICATION_CALL_020",
                        "WEALTHY_OPTION_CALLS_REPLICATION_CALL_025",
                        "WEALTHY_OPTION_CALLS_REPLICATION_CALL_030");
    }

    @Test
    void runsWealthyOptionPutsAndCallsTogether() throws Exception {
        LocalDate first = LocalDate.of(2026, 7, 20);
        LocalDate expiration = LocalDate.of(2026, 7, 21);
        insertVix(first.minusDays(1), "20");
        long runId = insertThetaRun();
        insertThetaQuote(runId, first, LocalTime.of(10, 0), expiration,
                "578", "0.50", "0.55", "-0.055");
        insertThetaQuote(runId, first, LocalTime.of(10, 0), expiration,
                "580", "0.60", "0.65", "-0.065");
        insertThetaQuote(runId, first, LocalTime.of(10, 0), expiration,
                "582", "0.70", "0.75", "-0.075");
        insertThetaQuote(runId, expiration, LocalTime.of(10, 0), expiration,
                "578", "0.02", "0.04", "-0.010");
        insertThetaQuote(runId, expiration, LocalTime.of(10, 0), expiration,
                "580", "0.02", "0.04", "-0.010");
        insertThetaQuote(runId, expiration, LocalTime.of(10, 0), expiration,
                "582", "0.02", "0.04", "-0.010");
        insertWoCallQuotes(first, expiration);

        HistoricalBacktestResult result = service.run(
                woRequest(first, expiration, "PUTS_AND_CALLS"));

        assertThat(result.woPositionMode())
                .isEqualTo(WoPositionMode.PUTS_AND_CALLS);
        assertThat(result.optionQuoteRows()).isEqualTo(12);
        assertThat(result.zeroDteQuoteRows()).isEqualTo(6);
        assertThat(result.report().trades()).isEqualTo(6);
        assertThat(result.report().tradeLog())
                .extracting(trade -> trade.strategyId())
                .contains(
                        "WEALTHY_OPTION_PUTS_AND_CALLS_REPLICATION_PUT_065",
                        "WEALTHY_OPTION_PUTS_AND_CALLS_REPLICATION_CALL_025");
    }

    @Test
    void rejectsHistoricalBacktestWithoutPriorVix() {
        LocalDate first = LocalDate.of(2026, 7, 20);
        long runId = insertThetaRun();
        insertThetaQuote(runId, first, LocalTime.of(15, 30),
                first.plusDays(1), "550", "0.15", "0.20", "-0.0032");

        assertThatThrownBy(() -> service.run(ernRequest(first, first)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No historical VIX close exists");
    }

    @Test
    void rejectsHistoricalBacktestWithVixOlderThanSevenDays() {
        LocalDate first = LocalDate.of(2026, 7, 20);
        insertVix(first.minusDays(8), "20");
        long runId = insertThetaRun();
        insertThetaQuote(runId, first, LocalTime.of(15, 30),
                first.plusDays(1), "550", "0.15", "0.20", "-0.0032");

        assertThatThrownBy(() -> service.run(ernRequest(first, first)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("is stale")
                .hasMessageContaining("8 days old");
    }

    @Test
    void recoversInvalidOpeningUnderlyingAsExitOnlyWithoutLookAhead() {
        LocalDate prior = LocalDate.of(2024, 12, 31);
        LocalDate tradingDate = LocalDate.of(2025, 1, 2);
        LocalDate expiration = tradingDate.plusDays(1);
        insertVix(prior, "20");
        insertSpxwQuote(prior, LocalTime.of(16, 0), expiration,
                "5800", "0.50", "0.60", "-0.065", "5900");
        insertSpxwQuote(tradingDate, LocalTime.of(9, 30), expiration,
                "5800", "0.10", "0.20", "-0.010", "0");
        insertSpxwQuote(tradingDate, LocalTime.of(9, 35), expiration,
                "5800", "0.10", "0.15", "-0.010", "5925");

        var frames = new ArrayList<MarketSnapshot>();
        HistoricalBacktestDataset dataset = dataRepository.load(
                "SPXW", tradingDate, tradingDate,
                0.055, 0.075,
                sessionRepository.loadRequired(tradingDate, tradingDate),
                frames::add);

        assertThat(dataset.invalidUnderlyingQuoteRows()).isEqualTo(1);
        assertThat(frames).hasSize(2);
        assertThat(frames.get(0).mode()).isEqualTo(MarketFrameMode.EXIT_ONLY);
        assertThat(frames.get(0).underlyingPrice())
                .isEqualByComparingTo("5900");
        assertThat(frames.get(1).mode()).isEqualTo(MarketFrameMode.NORMAL);
        assertThat(frames.get(1).underlyingPrice())
                .isEqualByComparingTo("5925");
    }

    @Test
    void ignoresFramesAfterAnEarlySessionClose() {
        LocalDate tradingDate = LocalDate.of(2025, 11, 28);
        LocalDate expiration = tradingDate.plusDays(3);
        insertVix(LocalDate.of(2025, 11, 26), "20");
        insertSpxwQuote(tradingDate, LocalTime.of(12, 55), expiration,
                "6600", "0.50", "0.60", "-0.065", "6800");
        insertSpxwQuote(tradingDate, LocalTime.of(13, 0), expiration,
                "6600", "0.45", "0.55", "-0.060", "6801");
        insertSpxwQuote(tradingDate, LocalTime.of(13, 5), expiration,
                "6600", "0.40", "0.50", "-0.055", "6802");

        var frames = new ArrayList<MarketSnapshot>();
        dataRepository.load("SPXW", tradingDate, tradingDate,
                0.055, 0.075,
                sessionRepository.loadRequired(tradingDate, tradingDate),
                frames::add);

        assertThat(frames).hasSize(2);
        assertThat(frames).extracting(MarketSnapshot::timestamp)
                .containsExactly(
                        tradingDate.atTime(12, 55)
                                .atZone(ZoneId.of("America/New_York"))
                                .toInstant(),
                        tradingDate.atTime(13, 0)
                                .atZone(ZoneId.of("America/New_York"))
                                .toInstant());
        assertThat(frames.get(1).mode()).isEqualTo(MarketFrameMode.NORMAL);
    }

    private HistoricalBacktestRequest ernRequest(
            LocalDate startDate,
            LocalDate endDate
    ) {
        return new HistoricalBacktestRequest(
                startDate, endDate, "XSP",
                HistoricalBacktestStrategy.EARLY_RETIREMENT_NOW_PUTS_ONLY,
                new BigDecimal("100000"), new BigDecimal("1.00"),
                100,
                100.0, 100.0, 5, 20.0, 10.0,
                null, 0.0032, 0.01, 2.0, 1.0);
    }

    private void seedSessions(LocalDate startDate, LocalDate endDate) {
        for (LocalDate date = startDate; !date.isAfter(endDate);
                date = date.plusDays(1)) {
            var session = CboeSessionCalendar.session(date);
            jdbc.update("""
                    INSERT INTO cboe_option_session (
                        product, session_date, status, open_time, close_time,
                        ruleset, source_url, source_sha256, imported_at
                    ) VALUES (?, ?, ?, ?, ?, 'TEST', 'TEST', 'TEST', ?)
                    """,
                    CboeSessionRepository.PRODUCT,
                    date.toString(),
                    session.map(value -> value.close().equals(
                                    CboeSessionCalendar.EARLY_CLOSE)
                                    ? "EARLY_CLOSE" : "OPEN")
                            .orElse("CLOSED"),
                    session.map(value -> value.open().toString()).orElse(null),
                    session.map(value -> value.close().toString()).orElse(null),
                    Instant.EPOCH.toString());
        }
    }

    private long insertThetaRun() {
        jdbc.update("""
                INSERT INTO theta_snapshot_run (
                    provider, underlying, status, rows_imported,
                    source_endpoint, mode, trading_date, interval_size,
                    start_time, end_time, request_signature, started_at,
                    completed_at
                ) VALUES (
                    'THETADATA', 'XSP', 'COMPLETED', 4,
                    '/option/history/greeks/first_order', 'HISTORICAL',
                    '2026-07-20', '5m', '10:00', '10:00', 'test',
                    '2026-08-01T10:00:00Z', '2026-08-01T10:01:00Z'
                )
                """);
        return jdbc.queryForObject(
                "SELECT last_insert_rowid()", Long.class);
    }

    private void insertThetaQuote(
            long runId,
            LocalDate tradingDate,
            LocalTime time,
            LocalDate expiration,
            String strike,
            String bid,
            String ask,
            String delta
    ) {
        String timestamp = tradingDate.atTime(time)
                .atZone(ZoneId.of("America/New_York"))
                .toInstant().toString();
        jdbc.update("""
                INSERT INTO theta_put_snapshot (
                    underlying, quote_timestamp,
                    expiration, option_type, strike, bid, ask, delta, theta,
                    vega, rho, implied_volatility, underlying_timestamp,
                    underlying_price
                ) VALUES (
                    'XSP', ?, ?, 0, ?, ?, ?, ?, -0.05,
                    0.10, -0.01, 0.25, ?, 600
                )
                """, Instant.parse(timestamp).getEpochSecond(),
                expiration.toEpochDay(), strike, bid, ask, delta,
                Instant.parse(timestamp).getEpochSecond());
    }

    private void insertSpxwQuote(
            LocalDate tradingDate,
            LocalTime time,
            LocalDate expiration,
            String strike,
            String bid,
            String ask,
            String delta,
            String underlyingPrice
    ) {
        String timestamp = tradingDate.atTime(time)
                .atZone(ZoneId.of("America/New_York"))
                .toInstant().toString();
        jdbc.update("""
                INSERT INTO theta_put_snapshot (
                    underlying, quote_timestamp,
                    expiration, option_type, strike, bid, ask, delta, theta,
                    vega, rho, implied_volatility, underlying_timestamp,
                    underlying_price
                ) VALUES (
                    'SPXW', ?, ?, 0, ?, ?, ?, ?, -0.05,
                    0.10, -0.01, 0.25, ?, ?
                )
                """, Instant.parse(timestamp).getEpochSecond(),
                expiration.toEpochDay(), strike, bid, ask, delta,
                Instant.parse(timestamp).getEpochSecond(), underlyingPrice);
    }

    private HistoricalBacktestRequest woRequest(
            LocalDate first,
            LocalDate expiration,
            String positionMode
    ) throws Exception {
        return objectMapper.readValue("""
                {
                  "startDate": "%s",
                  "endDate": "%s",
                  "underlying": "XSP",
                  "strategy": "%s",
                  "initialCapital": 100000,
                  "commissionPerContractPerLeg": 0.25,
                  "simulatedAvailableFundsPercent": 100,
                  "woProfitTargetFillMode": "ASK_ONLY"
                }
                """.formatted(first, expiration,
                        switch (positionMode) {
                            case "CALLS_ONLY" ->
                                    "WEALTHY_OPTION_CALLS_REPLICATION";
                            case "PUTS_AND_CALLS" ->
                                    "WEALTHY_OPTION_PUTS_AND_CALLS_REPLICATION";
                            default -> "WEALTHY_OPTION_PUTS_REPLICATION";
                        }),
                HistoricalBacktestRequest.class);
    }

    private void insertWoCallQuotes(
            LocalDate first,
            LocalDate expiration
    ) {
        insertThetaCallQuote(first, LocalTime.of(10, 0), expiration,
                "622", "0.50", "0.55", "0.020");
        insertThetaCallQuote(first, LocalTime.of(10, 0), expiration,
                "624", "0.60", "0.65", "0.025");
        insertThetaCallQuote(first, LocalTime.of(10, 0), expiration,
                "626", "0.70", "0.75", "0.030");
        insertThetaCallQuote(expiration, LocalTime.of(10, 0), expiration,
                "622", "0.02", "0.04", "0.001");
        insertThetaCallQuote(expiration, LocalTime.of(10, 0), expiration,
                "624", "0.02", "0.04", "0.001");
        insertThetaCallQuote(expiration, LocalTime.of(10, 0), expiration,
                "626", "0.02", "0.04", "0.001");
    }

    private void insertThetaCallQuote(
            LocalDate tradingDate,
            LocalTime time,
            LocalDate expiration,
            String strike,
            String bid,
            String ask,
            String delta
    ) {
        long timestamp = tradingDate.atTime(time)
                .atZone(ZoneId.of("America/New_York"))
                .toInstant().getEpochSecond();
        jdbc.update("""
                INSERT INTO theta_call_snapshot (
                    underlying, quote_timestamp,
                    expiration, option_type, strike, bid, ask, delta, theta,
                    vega, rho, implied_volatility, underlying_timestamp,
                    underlying_price
                ) VALUES (
                    'XSP', ?, ?, 1, ?, ?, ?, ?, -0.05,
                    0.10, -0.01, 0.25, ?, 600
                )
                """, timestamp, expiration.toEpochDay(), strike, bid, ask,
                delta, timestamp);
    }

    private void insertVix(LocalDate date, String close) {
        jdbc.update("""
                INSERT INTO historical_index_price (
                    provider, symbol, price_date, open, high, low, close,
                    imported_at
                ) VALUES (
                    'CBOE', 'VIX', ?, ?, ?, ?, ?, '2026-08-01T10:00:00Z'
                )
                """, date.toString(), close, close, close, close);
    }
}
