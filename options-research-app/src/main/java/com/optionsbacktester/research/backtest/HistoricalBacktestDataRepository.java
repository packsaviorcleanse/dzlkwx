package com.optionsbacktester.research.backtest;

import com.optionsbacktester.domain.EventRiskLevel;
import com.optionsbacktester.domain.MarketFrameMode;
import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.OptionContract;
import com.optionsbacktester.domain.OptionQuote;
import com.optionsbacktester.domain.OptionType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.optionsbacktester.research.calendar.CboeSessionSchedule;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

@Repository
public class HistoricalBacktestDataRepository {

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final long MAX_HISTORICAL_VIX_AGE_DAYS = 7;
    private final JdbcTemplate jdbc;

    public HistoricalBacktestDataRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public HistoricalBacktestDataset load(
            String underlying,
            LocalDate startDate,
            LocalDate endDate,
            double minimumShortDelta,
            double maximumShortDelta,
            CboeSessionSchedule sessions,
            Consumer<MarketSnapshot> frameConsumer
    ) {
        return load(underlying, startDate, endDate, minimumShortDelta,
                maximumShortDelta, Set.of(OptionType.PUT), sessions,
                frameConsumer);
    }

    public HistoricalBacktestDataset load(
            String underlying,
            LocalDate startDate,
            LocalDate endDate,
            double minimumShortDelta,
            double maximumShortDelta,
            Set<OptionType> optionTypes,
            CboeSessionSchedule sessions,
            Consumer<MarketSnapshot> frameConsumer
    ) {
        Set<OptionType> requiredTypes = Set.copyOf(optionTypes);
        if (requiredTypes.isEmpty()) {
            throw new IllegalArgumentException(
                    "At least one option type is required");
        }
        for (OptionType optionType : requiredTypes) {
            if (!hasThetaData(underlying, startDate, endDate, optionType)) {
                throw new IllegalArgumentException(
                        "No ThetaData " + optionType.name().toLowerCase()
                                + " intraday quotes exist for the requested range"
                );
            }
        }
        return loadTheta(
                underlying, startDate, endDate,
                minimumShortDelta, maximumShortDelta, requiredTypes,
                sessions, frameConsumer);
    }

    private boolean hasThetaData(
            String underlying,
            LocalDate startDate,
            LocalDate endDate,
            OptionType optionType
    ) {
        Instant from = startDate.atStartOfDay(NEW_YORK).toInstant();
        Instant to = endDate.plusDays(1).atStartOfDay(NEW_YORK).toInstant();
        Integer count = jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM %s
                WHERE underlying = ?
                  AND quote_timestamp >= ? AND quote_timestamp < ?
                    LIMIT 1
                )
                """.formatted(tableFor(optionType)), Integer.class, underlying,
                from.getEpochSecond(), to.getEpochSecond());
        return count != null && count == 1;
    }

    private HistoricalBacktestDataset loadTheta(
            String underlying,
            LocalDate startDate,
            LocalDate endDate,
            double minimumShortDelta,
            double maximumShortDelta,
            Set<OptionType> optionTypes,
            CboeSessionSchedule sessions,
            Consumer<MarketSnapshot> frameConsumer
    ) {
        Instant from = startDate.atStartOfDay(NEW_YORK).toInstant();
        Instant to = endDate.plusDays(1).atStartOfDay(NEW_YORK).toInstant();
        String snapshotSource = snapshotSource(optionTypes);
        Integer invalidUnderlyingRows = jdbc.queryForObject("""
                SELECT COUNT(*) FROM %s
                WHERE underlying = ?
                  AND quote_timestamp >= ? AND quote_timestamp < ?
                  AND (underlying_price IS NULL OR underlying_price <= 0)
                """.formatted(snapshotSource), Integer.class, underlying,
                from.getEpochSecond(), to.getEpochSecond());
        NavigableMap<LocalDate, BigDecimal> historicalVix = loadVix(endDate);
        PriorUnderlying priorUnderlying = lastValidUnderlying(
                underlying, from, optionTypes);
        ThetaFrameAccumulator accumulator = new ThetaFrameAccumulator(
                underlying, historicalVix,
                minimumShortDelta, maximumShortDelta, frameConsumer,
                priorUnderlying, sessions);
        jdbc.query("""
                SELECT quote_timestamp, expiration, option_type, strike, bid, ask,
                       underlying_price, implied_volatility, delta, theta, vega
                FROM %s
                WHERE underlying = ?
                  AND quote_timestamp >= ? AND quote_timestamp < ?
                  AND bid IS NOT NULL AND ask IS NOT NULL AND ask >= bid
                  AND implied_volatility IS NOT NULL
                  AND delta IS NOT NULL
                ORDER BY quote_timestamp, expiration, option_type, strike
                """.formatted(snapshotSource), result -> {
            while (result.next()) {
                accumulator.accept(new ThetaBacktestQuoteRow(
                Instant.ofEpochSecond(result.getLong("quote_timestamp")),
                LocalDate.ofEpochDay(result.getLong("expiration")),
                optionType(result.getInt("option_type")),
                BigDecimal.valueOf(result.getDouble("strike")),
                BigDecimal.valueOf(result.getDouble("bid")),
                BigDecimal.valueOf(result.getDouble("ask")),
                nullableDecimal(result, "underlying_price"),
                BigDecimal.valueOf(result.getDouble("implied_volatility")),
                BigDecimal.valueOf(result.getDouble("delta")),
                nullableDecimal(result, "theta"),
                nullableDecimal(result, "vega")
                ));
            }
            return null;
        }, underlying, from.getEpochSecond(), to.getEpochSecond());
        accumulator.finish();
        if (accumulator.frameCount() == 0) {
            throw new IllegalArgumentException(
                    "No usable ThetaData option snapshots exist for the requested range");
        }

        return new HistoricalBacktestDataset(
                accumulator.frameCount(),
                accumulator.tradingDays(),
                accumulator.quoteRows(),
                accumulator.shortCandidateDays(),
                invalidUnderlyingRows == null ? 0 : invalidUnderlyingRows,
                accumulator.zeroDteQuoteRows()
        );
    }

    private MarketSnapshot thetaFrame(
            String underlying,
            Instant timestamp,
            List<ThetaBacktestQuoteRow> rows,
            BigDecimal vix,
            BigDecimal underlyingPrice,
            MarketFrameMode mode,
            java.time.LocalTime sessionClose
    ) {
        List<OptionQuote> quotes = rows.stream()
                .map(row -> new OptionQuote(
                        contract(underlying, row.expiration(), row.strike(),
                                row.optionType()),
                        timestamp,
                        row.bid(),
                        row.ask(),
                        row.delta(),
                        row.impliedVolatility(),
                        underlyingPrice,
                        null,
                        row.theta(),
                        row.vega(),
                        "THETADATA_FIRST_ORDER"
                ))
                .toList();
        return new MarketSnapshot(
                timestamp,
                underlying,
                underlyingPrice,
                vix,
                EventRiskLevel.NORMAL,
                quotes,
                mode,
                sessionClose
        );
    }

    private PriorUnderlying lastValidUnderlying(
            String underlying,
            Instant before,
            Set<OptionType> optionTypes
    ) {
        String snapshotSource = snapshotSource(optionTypes);
        List<PriorUnderlying> values = jdbc.query("""
                SELECT quote_timestamp, underlying_price
                FROM %s
                WHERE underlying = ?
                  AND quote_timestamp < ?
                  AND underlying_price IS NOT NULL
                  AND underlying_price > 0
                ORDER BY quote_timestamp DESC
                LIMIT 1
                """.formatted(snapshotSource), (result, rowNumber) -> new PriorUnderlying(
                        Instant.ofEpochSecond(
                                result.getLong("quote_timestamp")),
                        BigDecimal.valueOf(
                                result.getDouble("underlying_price"))),
                underlying, before.getEpochSecond());
        return values.isEmpty() ? null : values.get(0);
    }

    private String snapshotSource(Set<OptionType> optionTypes) {
        if (optionTypes.size() == 1) {
            return tableFor(optionTypes.iterator().next());
        }
        if (optionTypes.equals(Set.of(OptionType.PUT, OptionType.CALL))) {
            return "(SELECT * FROM theta_put_snapshot UNION ALL "
                    + "SELECT * FROM theta_call_snapshot)";
        }
        throw new IllegalArgumentException(
                "Unsupported option type selection: " + optionTypes);
    }

    private String tableFor(OptionType optionType) {
        return switch (optionType) {
            case PUT -> "theta_put_snapshot";
            case CALL -> "theta_call_snapshot";
        };
    }

    private NavigableMap<LocalDate, BigDecimal> loadVix(LocalDate endDate) {
        NavigableMap<LocalDate, BigDecimal> values = new TreeMap<>();
        jdbc.queryForList("""
                SELECT price_date, close
                FROM historical_index_price
                WHERE provider = 'CBOE' AND symbol = 'VIX'
                  AND price_date <= ?
                ORDER BY price_date
                """, endDate.toString()).forEach(row -> values.put(
                LocalDate.parse((String) row.get("price_date")),
                BigDecimal.valueOf(((Number) row.get("close")).doubleValue())
        ));
        return values;
    }

    private OptionContract contract(
            String underlying,
            LocalDate expiration,
            BigDecimal strike,
            OptionType optionType
    ) {
        return new OptionContract(
                underlying, underlying, expiration, strike,
                optionType, 100);
    }

    private static BigDecimal nullableDecimal(
            ResultSet result,
            String column
    ) throws SQLException {
        double value = result.getDouble(column);
        return result.wasNull() ? null : BigDecimal.valueOf(value);
    }

    private static OptionType optionType(int value) {
        return switch (value) {
            case 0 -> OptionType.PUT;
            case 1 -> OptionType.CALL;
            default -> throw new IllegalArgumentException(
                    "Unsupported stored option type: " + value);
        };
    }

    private record ThetaBacktestQuoteRow(
            Instant timestamp,
            LocalDate expiration,
            OptionType optionType,
            BigDecimal strike,
            BigDecimal bid,
            BigDecimal ask,
            BigDecimal underlyingPrice,
            BigDecimal impliedVolatility,
            BigDecimal delta,
            BigDecimal theta,
            BigDecimal vega
    ) {
    }

    private record PriorUnderlying(
            Instant timestamp,
            BigDecimal price
    ) {
    }

    /**
     * Builds and emits one market frame at a time while JDBC advances through
     * the ordered result set. Completed frames and their option chains are not
     * retained by the repository.
     */
    private final class ThetaFrameAccumulator {
        private final String underlying;
        private final NavigableMap<LocalDate, BigDecimal> historicalVix;
        private final Set<LocalDate> tradingDates = new HashSet<>();
        private final Set<LocalDate> shortCandidateDates = new HashSet<>();
        private final List<ThetaBacktestQuoteRow> currentRows =
                new ArrayList<>();
        private final double minimumShortDelta;
        private final double maximumShortDelta;
        private final Consumer<MarketSnapshot> frameConsumer;
        private final CboeSessionSchedule sessions;
        private Instant currentTimestamp;
        private BigDecimal lastValidUnderlyingPrice;
        private Instant lastValidUnderlyingTimestamp;
        private int frameCount;
        private int quoteRows;
        private int zeroDteQuoteRows;

        private ThetaFrameAccumulator(
                String underlying,
                NavigableMap<LocalDate, BigDecimal> historicalVix,
                double minimumShortDelta,
                double maximumShortDelta,
                Consumer<MarketSnapshot> frameConsumer,
                PriorUnderlying priorUnderlying,
                CboeSessionSchedule sessions
        ) {
            this.underlying = underlying;
            this.historicalVix = historicalVix;
            this.minimumShortDelta = minimumShortDelta;
            this.maximumShortDelta = maximumShortDelta;
            this.frameConsumer = frameConsumer;
            this.sessions = sessions;
            if (priorUnderlying != null) {
                this.lastValidUnderlyingPrice = priorUnderlying.price();
                this.lastValidUnderlyingTimestamp = priorUnderlying.timestamp();
            }
        }

        private void accept(ThetaBacktestQuoteRow row) {
            if (currentTimestamp != null
                    && !currentTimestamp.equals(row.timestamp())) {
                flush();
            }
            currentTimestamp = row.timestamp();
            currentRows.add(row);
        }

        private void finish() {
            flush();
        }

        private void flush() {
            if (currentRows.isEmpty()) {
                return;
            }
            LocalDate tradingDate = currentTimestamp
                    .atZone(NEW_YORK).toLocalDate();
            var session = sessions.required(tradingDate);
            if (!session.isOpen()) {
                currentRows.clear();
                return;
            }
            var marketTime = currentTimestamp.atZone(NEW_YORK).toLocalTime();
            if (marketTime.isBefore(session.open())
                    || marketTime.isAfter(session.close())) {
                currentRows.clear();
                return;
            }

            List<ThetaBacktestQuoteRow> validRows = currentRows.stream()
                    .filter(row -> row.underlyingPrice() != null
                            && row.underlyingPrice().signum() > 0)
                    .toList();
            MarketFrameMode mode = MarketFrameMode.NORMAL;
            BigDecimal underlyingPrice;
            if (!validRows.isEmpty()) {
                currentRows.clear();
                currentRows.addAll(validRows);
                underlyingPrice = validRows.get(0).underlyingPrice();
                lastValidUnderlyingPrice = underlyingPrice;
                lastValidUnderlyingTimestamp = currentTimestamp;
            } else if (marketTime.equals(session.open())
                    && lastValidUnderlyingPrice != null
                    && lastValidUnderlyingTimestamp != null
                    && lastValidUnderlyingTimestamp.atZone(NEW_YORK)
                            .toLocalDate().equals(
                                    sessions.previousOpenDate(tradingDate))) {
                underlyingPrice = lastValidUnderlyingPrice;
                mode = MarketFrameMode.EXIT_ONLY;
            } else {
                currentRows.clear();
                return;
            }
            Map.Entry<LocalDate, BigDecimal> knownVix =
                    historicalVix.lowerEntry(tradingDate);
            if (knownVix == null) {
                throw new IllegalArgumentException(
                        "No historical VIX close exists before " + tradingDate
                                + "; import Cboe VIX history beginning before the backtest start date");
            }
            long vixAgeDays = ChronoUnit.DAYS.between(
                    knownVix.getKey(), tradingDate);
            if (vixAgeDays > MAX_HISTORICAL_VIX_AGE_DAYS) {
                throw new IllegalArgumentException(
                        "Historical VIX close for " + tradingDate
                                + " is stale: latest prior close is "
                                + knownVix.getKey() + " (" + vixAgeDays
                                + " days old); import the missing Cboe VIX range");
            }
            BigDecimal vix = knownVix.getValue();
            MarketSnapshot frame = thetaFrame(
                    underlying, currentTimestamp, currentRows, vix,
                    underlyingPrice, mode, session.close());
            if (mode == MarketFrameMode.NORMAL
                    && frame.optionChain().stream().anyMatch(quote -> {
                double delta = quote.delta().abs().doubleValue();
                return delta >= minimumShortDelta
                        && delta <= maximumShortDelta;
            })) {
                shortCandidateDates.add(tradingDate);
            }
            frameConsumer.accept(frame);
            frameCount++;
            tradingDates.add(tradingDate);
            quoteRows += currentRows.size();
            zeroDteQuoteRows += (int) currentRows.stream()
                    .filter(row -> row.expiration().equals(tradingDate))
                    .count();
            currentRows.clear();
        }

        private int frameCount() {
            return frameCount;
        }

        private int tradingDays() {
            return tradingDates.size();
        }

        private int quoteRows() {
            return quoteRows;
        }

        private int zeroDteQuoteRows() {
            return zeroDteQuoteRows;
        }

        private long shortCandidateDays() {
            return shortCandidateDates.size();
        }

    }

}
