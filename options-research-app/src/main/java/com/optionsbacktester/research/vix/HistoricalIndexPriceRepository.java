// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.vix;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.time.LocalDate;
import java.util.List;

@Repository
public class HistoricalIndexPriceRepository {

    private static final String PROVIDER = "CBOE";
    private static final String SYMBOL = "VIX";

    private final JdbcTemplate jdbc;

    public HistoricalIndexPriceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void saveAll(List<CboeVixPrice> prices) {
        jdbc.batchUpdate("""
                INSERT INTO historical_index_price (
                    provider, symbol, price_date, open, high, low, close,
                    imported_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(provider, symbol, price_date) DO UPDATE SET
                    open = excluded.open,
                    high = excluded.high,
                    low = excluded.low,
                    close = excluded.close,
                    imported_at = excluded.imported_at
                """, prices, 500, (PreparedStatement statement, CboeVixPrice price) -> {
            statement.setString(1, PROVIDER);
            statement.setString(2, SYMBOL);
            statement.setString(3, price.priceDate().toString());
            statement.setBigDecimal(4, price.open());
            statement.setBigDecimal(5, price.high());
            statement.setBigDecimal(6, price.low());
            statement.setBigDecimal(7, price.close());
            statement.setString(8, price.importedAt().toString());
        });
    }

    public long count(LocalDate startDate, LocalDate endDate) {
        Long count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM historical_index_price
                WHERE provider = ? AND symbol = ?
                  AND price_date BETWEEN ? AND ?
                """, Long.class, PROVIDER, SYMBOL,
                startDate.toString(), endDate.toString());
        return count == null ? 0 : count;
    }
}
