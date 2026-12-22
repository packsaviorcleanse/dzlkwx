package com.optionsbacktester.research.vix;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

@Component
public final class CboeVixCsvParser {

    private static final String HEADER = "DATE,OPEN,HIGH,LOW,CLOSE";
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("MM/dd/uuuu");

    private final Clock clock;

    public CboeVixCsvParser() {
        this(Clock.systemUTC());
    }

    CboeVixCsvParser(Clock clock) {
        this.clock = clock;
    }

    public List<CboeVixPrice> parse(String csv) {
        if (csv == null || csv.isBlank()) {
            throw new IllegalArgumentException("Cboe VIX CSV is empty");
        }
        String[] lines = csv.replace("\r", "").split("\n");
        if (lines.length == 0
                || !HEADER.equals(lines[0].replace("\uFEFF", "").trim())) {
            throw new IllegalArgumentException("Unexpected Cboe VIX CSV header");
        }

        Instant importedAt = clock.instant();
        List<CboeVixPrice> prices = new ArrayList<>(lines.length - 1);
        for (int index = 1; index < lines.length; index++) {
            String line = lines[index].trim();
            if (line.isEmpty()) {
                continue;
            }
            prices.add(parseLine(line, index + 1, importedAt));
        }
        if (prices.isEmpty()) {
            throw new IllegalArgumentException("Cboe VIX CSV has no price rows");
        }
        return List.copyOf(prices);
    }

    private CboeVixPrice parseLine(
            String line,
            int lineNumber,
            Instant importedAt
    ) {
        String[] fields = line.split(",", -1);
        if (fields.length != 5) {
            throw invalidLine(lineNumber);
        }
        try {
            LocalDate date = LocalDate.parse(fields[0].trim(), DATE_FORMAT);
            BigDecimal open = positive(fields[1], lineNumber);
            BigDecimal high = positive(fields[2], lineNumber);
            BigDecimal low = positive(fields[3], lineNumber);
            BigDecimal close = positive(fields[4], lineNumber);
            return new CboeVixPrice(
                    date, open, high, low, close, importedAt
            );
        } catch (DateTimeParseException | NumberFormatException exception) {
            throw invalidLine(lineNumber);
        }
    }

    private BigDecimal positive(String value, int lineNumber) {
        BigDecimal parsed = new BigDecimal(value.trim());
        if (parsed.signum() <= 0) {
            throw invalidLine(lineNumber);
        }
        return parsed;
    }

    private IllegalArgumentException invalidLine(int lineNumber) {
        return new IllegalArgumentException(
                "Invalid Cboe VIX CSV row at line " + lineNumber
        );
    }
}
