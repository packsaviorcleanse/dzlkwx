// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.thetadata;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.GZIPOutputStream;

@Service
public class ThetaHistoricalImportService {

    private static final Logger log =
            LoggerFactory.getLogger(ThetaHistoricalImportService.class);
    private static final String PROVIDER = "THETADATA";
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private final ThetaDataProperties properties;
    private final ThetaDataClient client;
    private final ThetaDataParser parser;
    private final ThetaHistoricalRepository repository;
    private final TransactionTemplate transactions;

    public ThetaHistoricalImportService(
            ThetaDataProperties properties,
            ThetaDataClient client,
            ThetaDataParser parser,
            ThetaHistoricalRepository repository,
            TransactionTemplate transactions
    ) {
        this.properties = properties;
        this.client = client;
        this.parser = parser;
        this.repository = repository;
        this.transactions = transactions;
    }

    public ThetaHistoricalImportResult importRange(
            ThetaHistoricalImportRequest request
    ) {
        ValidatedRequest validated = validate(request);
        Set<LocalDate> availableExpirations = parser.parseExpirations(
                client.fetchExpirations(validated.underlying()),
                validated.underlying());
        MutableResult result = new MutableResult(validated);
        ExecutorService downloads = Executors.newFixedThreadPool(
                properties.maximumConcurrentRequests());
        try {
            for (LocalDate date = validated.startDate();
                 !date.isAfter(validated.endDate());
                 date = date.plusDays(1)) {
                result.requestedDays++;
                if (isWeekend(date)) {
                    result.skippedWeekends++;
                    continue;
                }
                if (!validated.force()
                        && repository.isHistoricalCompleted(
                        validated.underlying(), date, validated.signature(),
                        validated.right())) {
                    result.skippedCompletedDays++;
                    continue;
                }
                importDay(date, validated, availableExpirations, result,
                        downloads);
            }
        } finally {
            downloads.shutdownNow();
        }
        repository.optimizeQueryPlanner();
        return result.toImmutable();
    }

    private void importDay(
            LocalDate tradingDate,
            ValidatedRequest request,
            Set<LocalDate> availableExpirations,
            MutableResult result,
            ExecutorService downloads
    ) {
        long runId = repository.beginHistorical(
                request.underlying(), tradingDate, request.interval(),
                request.startTime(), request.endTime(), request.signature(),
                request.right());
        try {
            List<LocalDate> expirations = availableExpirations.stream()
                    .filter(expiration -> withinDte(
                            tradingDate, expiration,
                            properties.minimumDte(), properties.maximumDte()))
                    .sorted()
                    .toList();
            if (expirations.isEmpty()) {
                repository.complete(runId, 0, null, sha256(new byte[0]));
                result.importedDays++;
                result.daysWithoutExpirations++;
                return;
            }

            long fetchStarted = System.nanoTime();
            List<Future<DownloadedExpiration>> futures = expirations.stream()
                    .map(expiration -> downloads.submit(() -> download(
                            request, tradingDate, expiration)))
                    .toList();
            List<ThetaOptionSnapshot> rows = new ArrayList<>();
            MessageDigest combinedChecksum = sha256Digest();
            for (Future<DownloadedExpiration> future : futures) {
                DownloadedExpiration downloaded = await(future, futures);
                combinedChecksum.update(downloaded.bytes());
                rows.addAll(downloaded.rows());
                result.expirationRequests++;
            }
            long fetchMillis = elapsedMillis(fetchStarted);
            Instant from = tradingDate.atTime(request.startTime())
                    .atZone(NEW_YORK).toInstant();
            Instant to = tradingDate.atTime(request.endTime())
                    .atZone(NEW_YORK).toInstant();
            String rawPath = properties.archiveRawResponses()
                    ? Path.of("history", request.right().apiValue(),
                            request.underlying(),
                            tradingDate.toString())
                    .toString().replace('\\', '/')
                    : null;
            String checksum = HexFormat.of().formatHex(
                    combinedChecksum.digest());
            long databaseStarted = System.nanoTime();
            transactions.executeWithoutResult(status -> {
                repository.deleteRange(
                        request.underlying(), from, to, request.right());
                repository.insertHistorical(
                        rows, properties.databaseBatchSize(), request.right());
                repository.complete(
                        runId, rows.size(), rawPath, checksum);
            });
            long databaseMillis = elapsedMillis(databaseStarted);
            result.importedDays++;
            result.rowsStored += rows.size();
            log.info(
                    "ThetaData historical snapshots saved: date={}, "
                            + "underlying={}, right={}, expirations={}, interval={}, "
                            + "rows={}, downloadParseArchiveMs={}, databaseMs={}",
                    tradingDate, request.underlying(), request.right().apiValue(),
                    expirations.size(), request.interval(), rows.size(), fetchMillis,
                    databaseMillis
            );
        } catch (RuntimeException exception) {
            repository.fail(runId, exception.getMessage());
            result.failedDays++;
            result.errors.add(tradingDate + ": " + exception.getMessage());
            log.warn(
                    "ThetaData historical import failed: date={}, error={}",
                    tradingDate, exception.getMessage());
        }
    }

    private DownloadedExpiration download(
            ValidatedRequest request,
            LocalDate tradingDate,
            LocalDate expiration
    ) {
        String body = client.fetchHistoricalFirstOrderGreeks(
                request.underlying(), tradingDate, expiration,
                request.startTime(), request.endTime(), request.interval(),
                request.strikeRange(), request.right().apiValue());
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        if (properties.archiveRawResponses()) {
            archive(request.underlying(), request.right(), tradingDate,
                    expiration, bytes);
        }
        return new DownloadedExpiration(
                bytes, parser.parse(body, request.underlying()));
    }

    private DownloadedExpiration await(
            Future<DownloadedExpiration> future,
            List<Future<DownloadedExpiration>> allFutures
    ) {
        try {
            return future.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            allFutures.forEach(item -> item.cancel(true));
            throw new IllegalStateException(
                    "Interrupted while importing ThetaData history", exception);
        } catch (ExecutionException exception) {
            allFutures.forEach(item -> item.cancel(true));
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IllegalStateException(
                    "Cannot import ThetaData history", cause);
        }
    }

    private long elapsedMillis(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000;
    }

    private void archive(
            String underlying,
            ThetaOptionRight right,
            LocalDate tradingDate,
            LocalDate expiration,
            byte[] bytes
    ) {
        Path relative = Path.of(
                "history", right.apiValue(), underlying,
                tradingDate.toString(),
                expiration + ".json.gz");
        Path root = properties.rawDirectory().toAbsolutePath().normalize();
        Path file = root.resolve(relative).normalize();
        if (!file.startsWith(root)) {
            throw new IllegalStateException(
                    "ThetaData historical path escapes the raw directory");
        }
        try {
            Files.createDirectories(file.getParent());
            try (GZIPOutputStream output = new GZIPOutputStream(
                    Files.newOutputStream(file))) {
                output.write(bytes);
            }
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Cannot archive ThetaData history for " + tradingDate
                            + " / " + expiration + ": "
                            + exception.getMessage(),
                    exception
            );
        }
    }

    private boolean withinDte(
            LocalDate tradingDate,
            LocalDate expiration,
            int minimumDte,
            int maximumDte
    ) {
        long dte = ChronoUnit.DAYS.between(tradingDate, expiration);
        return dte >= minimumDte && dte <= maximumDte;
    }

    private boolean isWeekend(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SATURDAY
                || date.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private String sha256(byte[] bytes) {
        return HexFormat.of().formatHex(sha256Digest().digest(bytes));
    }

    private ValidatedRequest validate(ThetaHistoricalImportRequest request) {
        if (request == null || request.startDate() == null
                || request.endDate() == null) {
            throw new IllegalArgumentException(
                    "startDate and endDate are required");
        }
        if (request.endDate().isBefore(request.startDate())) {
            throw new IllegalArgumentException(
                    "endDate cannot be before startDate");
        }
        long days = ChronoUnit.DAYS.between(
                request.startDate(), request.endDate()) + 1;
        if (properties.maximumImportCalendarDays() < 1) {
            throw new IllegalStateException(
                    "maximumImportCalendarDays must be positive");
        }
        if (properties.maximumConcurrentRequests() < 1
                || properties.maximumConcurrentRequests() > 16) {
            throw new IllegalStateException(
                    "maximumConcurrentRequests must be between 1 and 16");
        }
        if (properties.databaseBatchSize() < 1
                || properties.databaseBatchSize() > 10_000) {
            throw new IllegalStateException(
                    "databaseBatchSize must be between 1 and 10000");
        }
        if (days > properties.maximumImportCalendarDays()) {
            throw new IllegalArgumentException(
                    "A ThetaData import is limited to "
                            + properties.maximumImportCalendarDays()
                            + " calendar days");
        }
        String underlying = request.underlying() == null
                || request.underlying().isBlank()
                ? properties.defaultUnderlying()
                : request.underlying();
        underlying = underlying.trim().toUpperCase(Locale.ROOT);
        if (!underlying.matches("[A-Z0-9.]{1,12}")) {
            throw new IllegalArgumentException("underlying is invalid");
        }
        LocalTime startTime = request.startTime() == null
                ? properties.historicalStartTime() : request.startTime();
        LocalTime endTime = request.endTime() == null
                ? properties.historicalEndTime() : request.endTime();
        if (endTime.isBefore(startTime)) {
            throw new IllegalArgumentException(
                    "endTime cannot be before startTime");
        }
        int strikeRange = request.strikeRange() == null
                ? properties.strikeRange() : request.strikeRange();
        if (strikeRange < 1 || strikeRange > 500) {
            throw new IllegalArgumentException(
                    "strikeRange must be between 1 and 500");
        }
        String interval = properties.historicalInterval();
        ThetaOptionRight right = ThetaOptionRight.parse(
                request.right() == null || request.right().isBlank()
                        ? properties.right() : request.right());
        String signature = String.join("|",
                interval, startTime.toString(), endTime.toString(),
                String.valueOf(properties.minimumDte()),
                String.valueOf(properties.maximumDte()),
                String.valueOf(strikeRange), right.apiValue());
        return new ValidatedRequest(
                request.startDate(), request.endDate(), underlying,
                startTime, endTime, strikeRange, interval,
                right, request.forceRequested(), signature);
    }

    private record ValidatedRequest(
            LocalDate startDate,
            LocalDate endDate,
            String underlying,
            LocalTime startTime,
            LocalTime endTime,
            int strikeRange,
            String interval,
            ThetaOptionRight right,
            boolean force,
            String signature
    ) {
    }

    private record DownloadedExpiration(
            byte[] bytes,
            List<ThetaOptionSnapshot> rows
    ) {
    }

    private static final class MutableResult {
        private final ValidatedRequest request;
        private int requestedDays;
        private int importedDays;
        private int skippedWeekends;
        private int skippedCompletedDays;
        private int daysWithoutExpirations;
        private int failedDays;
        private int expirationRequests;
        private long rowsStored;
        private final List<String> errors = new ArrayList<>();

        private MutableResult(ValidatedRequest request) {
            this.request = request;
        }

        private ThetaHistoricalImportResult toImmutable() {
            return new ThetaHistoricalImportResult(
                    PROVIDER, request.underlying(), request.right().apiValue(),
                    request.startDate(),
                    request.endDate(), request.interval(), requestedDays,
                    importedDays, skippedWeekends, skippedCompletedDays,
                    daysWithoutExpirations, failedDays, expirationRequests,
                    rowsStored, List.copyOf(errors));
        }
    }
}
