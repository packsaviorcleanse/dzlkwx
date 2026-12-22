// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.vix;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;

@Service
public class CboeVixImportService {

    private static final Logger log =
            LoggerFactory.getLogger(CboeVixImportService.class);

    private final CboeVixProperties properties;
    private final CboeVixCsvClient client;
    private final CboeVixCsvParser parser;
    private final HistoricalIndexPriceRepository repository;
    private final TransactionTemplate transactions;
    private final Clock clock;

    @Autowired
    public CboeVixImportService(
            CboeVixProperties properties,
            CboeVixCsvClient client,
            CboeVixCsvParser parser,
            HistoricalIndexPriceRepository repository,
            TransactionTemplate transactions
    ) {
        this(
                properties, client, parser, repository, transactions,
                Clock.systemUTC()
        );
    }

    CboeVixImportService(
            CboeVixProperties properties,
            CboeVixCsvClient client,
            CboeVixCsvParser parser,
            HistoricalIndexPriceRepository repository,
            TransactionTemplate transactions,
            Clock clock
    ) {
        this.properties = properties;
        this.client = client;
        this.parser = parser;
        this.repository = repository;
        this.transactions = transactions;
        this.clock = clock;
    }

    public CboeVixImportResult importHistory(CboeVixImportRequest request) {
        DateRange range = validate(request);
        String csv = client.download();
        List<CboeVixPrice> parsed = parser.parse(csv);
        List<CboeVixPrice> selected = parsed.stream()
                .filter(price -> !price.priceDate().isBefore(range.startDate()))
                .filter(price -> !price.priceDate().isAfter(range.endDate()))
                .toList();
        if (selected.isEmpty()) {
            throw new IllegalStateException(
                    "Cboe VIX file has no rows in the requested date range"
            );
        }

        ArchivedCsv archive = archive(csv);
        transactions.executeWithoutResult(status -> repository.saveAll(selected));
        long stored = repository.count(range.startDate(), range.endDate());
        LocalDate first = selected.get(0).priceDate();
        LocalDate last = selected.get(selected.size() - 1).priceDate();
        log.info(
                "Official Cboe VIX history saved: startDate={}, endDate={}, rows={}",
                first, last, selected.size()
        );
        return new CboeVixImportResult(
                "CBOE",
                "VIX",
                "DAILY_OHLC",
                range.startDate(),
                range.endDate(),
                first,
                last,
                parsed.size(),
                selected.size(),
                stored,
                archive.relativePath(),
                archive.sha256()
        );
    }

    private DateRange validate(CboeVixImportRequest request) {
        LocalDate today = LocalDate.now(clock);
        if (request == null
                || (request.startDate() == null && request.endDate() == null)) {
            return new DateRange(
                    defaultStartDate(today, properties.defaultYears()),
                    today
            );
        }
        if (request.startDate() == null || request.endDate() == null) {
            throw new IllegalArgumentException(
                    "startDate and endDate must either both be present or both be omitted"
            );
        }
        if (request.endDate().isBefore(request.startDate())) {
            throw new IllegalArgumentException(
                    "endDate cannot be before startDate"
            );
        }
        if (request.endDate().isAfter(today)) {
            throw new IllegalArgumentException("endDate cannot be in the future");
        }
        return new DateRange(request.startDate(), request.endDate());
    }

    static LocalDate defaultStartDate(LocalDate today, int defaultYears) {
        return today.minusYears(defaultYears).withDayOfYear(1);
    }

    private ArchivedCsv archive(String csv) {
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        Path rawRoot = properties.rawDirectory().toAbsolutePath().normalize();
        Path relative = Path.of("VIX_History.csv");
        Path file = rawRoot.resolve(relative).normalize();
        if (!file.startsWith(rawRoot)) {
            throw new IllegalStateException(
                    "Cboe VIX path escapes the configured raw directory"
            );
        }
        try {
            Files.createDirectories(rawRoot);
            Files.write(file, bytes);
            return new ArchivedCsv(
                    relative.toString().replace('\\', '/'),
                    sha256(bytes)
            );
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Cannot archive the Cboe VIX CSV",
                    exception
            );
        }
    }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(bytes)
            );
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private record DateRange(LocalDate startDate, LocalDate endDate) {
    }

    private record ArchivedCsv(String relativePath, String sha256) {
    }
}
