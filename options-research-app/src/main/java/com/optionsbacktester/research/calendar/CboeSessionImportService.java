package com.optionsbacktester.research.calendar;

import com.optionsbacktester.domain.CboeSessionCalendar;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

@Service
public class CboeSessionImportService {

    static final String RULESET = "CBOE_US_OPTIONS_V1";
    static final String SOURCE_URL =
            "https://www.cboe.com/us/options/holidays/csv/";
    private static final int DEFAULT_YEARS = 10;
    private static final int PRIOR_SESSION_BUFFER_DAYS = 7;
    private static final int MAX_REQUEST_DAYS = 3660;

    private final CboeSessionRepository repository;
    private final TransactionTemplate transactions;
    private final Path rawDirectory;
    private final Clock clock;

    @Autowired
    public CboeSessionImportService(
            CboeSessionRepository repository,
            TransactionTemplate transactions,
            @Value("${research.cboe-vix.raw-directory}") String rawDirectory
    ) {
        this(repository, transactions, Path.of(rawDirectory), Clock.systemUTC());
    }

    CboeSessionImportService(
            CboeSessionRepository repository,
            TransactionTemplate transactions,
            Path rawDirectory,
            Clock clock
    ) {
        this.repository = repository;
        this.transactions = transactions;
        this.rawDirectory = rawDirectory;
        this.clock = clock;
    }

    public CboeSessionImportResult importSessions(
            CboeSessionImportRequest request
    ) {
        DateRange requested = validate(request);
        LocalDate storedStart = requested.startDate()
                .minusDays(PRIOR_SESSION_BUFFER_DAYS);
        LocalDate storedEnd = requested.endDate()
                .plusDays(PRIOR_SESSION_BUFFER_DAYS);
        List<CboeOptionSession> sessions = generate(storedStart, storedEnd);
        String csv = csv(sessions, requested);
        ArchivedCsv archive = archive(csv, requested);
        Instant importedAt = clock.instant();
        transactions.executeWithoutResult(status -> repository.saveAll(
                sessions, RULESET, SOURCE_URL, archive.sha256(), importedAt));
        return new CboeSessionImportResult(
                "CBOE",
                CboeSessionRepository.PRODUCT,
                "DAILY_SESSION",
                RULESET,
                requested.startDate(),
                requested.endDate(),
                storedStart,
                storedEnd,
                sessions.size(),
                repository.count(storedStart, storedEnd),
                archive.relativePath(),
                archive.sha256(),
                SOURCE_URL
        );
    }

    private DateRange validate(CboeSessionImportRequest request) {
        LocalDate today = LocalDate.now(clock);
        if (request == null
                || (request.startDate() == null && request.endDate() == null)) {
            return new DateRange(
                    today.minusYears(DEFAULT_YEARS).withDayOfYear(1), today);
        }
        if (request.startDate() == null || request.endDate() == null) {
            throw new IllegalArgumentException(
                    "startDate and endDate must either both be present or both be omitted");
        }
        if (request.endDate().isBefore(request.startDate())) {
            throw new IllegalArgumentException(
                    "endDate cannot be before startDate");
        }
        if (request.endDate().isAfter(today)) {
            throw new IllegalArgumentException("endDate cannot be in the future");
        }
        long days = ChronoUnit.DAYS.between(
                request.startDate(), request.endDate()) + 1;
        if (days > MAX_REQUEST_DAYS) {
            throw new IllegalArgumentException(
                    "Cboe session imports are limited to 3,660 days");
        }
        return new DateRange(request.startDate(), request.endDate());
    }

    private List<CboeOptionSession> generate(
            LocalDate startDate,
            LocalDate endDate
    ) {
        List<CboeOptionSession> sessions = new ArrayList<>();
        for (LocalDate date = startDate; !date.isAfter(endDate);
                date = date.plusDays(1)) {
            var modeled = CboeSessionCalendar.session(date);
            if (modeled.isEmpty()) {
                sessions.add(new CboeOptionSession(
                        date, CboeSessionStatus.CLOSED, null, null));
            } else {
                var session = modeled.orElseThrow();
                CboeSessionStatus status = session.close().equals(
                        CboeSessionCalendar.EARLY_CLOSE)
                        ? CboeSessionStatus.EARLY_CLOSE
                        : CboeSessionStatus.OPEN;
                sessions.add(new CboeOptionSession(
                        date, status, session.open(), session.close()));
            }
        }
        return sessions;
    }

    private String csv(
            List<CboeOptionSession> sessions,
            DateRange requested
    ) {
        StringBuilder csv = new StringBuilder()
                .append("# ruleset=").append(RULESET).append('\n')
                .append("# official_source=").append(SOURCE_URL).append('\n')
                .append("# requested_start=").append(requested.startDate())
                .append('\n')
                .append("# requested_end=").append(requested.endDate())
                .append('\n')
                .append("session_date,status,open_time,close_time\n");
        for (CboeOptionSession session : sessions) {
            csv.append(session.date()).append(',')
                    .append(session.status()).append(',')
                    .append(session.open() == null ? "" : session.open())
                    .append(',')
                    .append(session.close() == null ? "" : session.close())
                    .append('\n');
        }
        return csv.toString();
    }

    private ArchivedCsv archive(String csv, DateRange range) {
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        Path root = rawDirectory.toAbsolutePath().normalize();
        Path relative = Path.of("CBOE_Sessions_" + range.startDate()
                + "_" + range.endDate() + ".csv");
        Path file = root.resolve(relative).normalize();
        if (!file.startsWith(root)) {
            throw new IllegalStateException(
                    "Cboe session path escapes the configured raw directory");
        }
        try {
            Files.createDirectories(root);
            Files.write(file, bytes);
            return new ArchivedCsv(
                    relative.toString().replace('\\', '/'), sha256(bytes));
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Cannot archive the Cboe session CSV", exception);
        }
    }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private record DateRange(LocalDate startDate, LocalDate endDate) {
    }

    private record ArchivedCsv(String relativePath, String sha256) {
    }
}
