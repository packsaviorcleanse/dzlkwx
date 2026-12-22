// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.backtest;

import com.optionsbacktester.domain.MarketSnapshot;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

final class HistoricalBacktestProgressLogger
        implements Consumer<MarketSnapshot> {

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private final HistoricalBacktestStrategy strategy;
    private final LocalDate requestedStart;
    private final LocalDate requestedEnd;
    private final Consumer<MarketSnapshot> delegate;
    private final Consumer<String> log;
    private final long startedAtNanos;
    private LocalDate nextMilestone;
    private LocalDate lastProcessedDate;
    private long processedFrames;

    HistoricalBacktestProgressLogger(
            HistoricalBacktestStrategy strategy,
            LocalDate requestedStart,
            LocalDate requestedEnd,
            Consumer<MarketSnapshot> delegate,
            Consumer<String> log
    ) {
        this.strategy = Objects.requireNonNull(strategy, "strategy is required");
        this.requestedStart = Objects.requireNonNull(
                requestedStart, "requestedStart is required");
        this.requestedEnd = Objects.requireNonNull(
                requestedEnd, "requestedEnd is required");
        this.delegate = Objects.requireNonNull(delegate, "delegate is required");
        this.log = Objects.requireNonNull(log, "log is required");
        this.startedAtNanos = System.nanoTime();
        this.nextMilestone = requestedStart.plusMonths(6);
    }

    @Override
    public void accept(MarketSnapshot frame) {
        LocalDate frameDate = frame.timestamp()
                .atZone(NEW_YORK)
                .toLocalDate();
        if (processedFrames == 0) {
            lastProcessedDate = frameDate;
            log.accept(progressMessage("START"));
        }
        delegate.accept(frame);
        processedFrames++;
        lastProcessedDate = frameDate;
        while (!lastProcessedDate.isBefore(nextMilestone)
                && !nextMilestone.isAfter(requestedEnd)) {
            log.accept(progressMessage("6M"));
            nextMilestone = nextMilestone.plusMonths(6);
        }
    }

    void complete() {
        log.accept(progressMessage("DONE"));
    }

    private String progressMessage(String status) {
        long totalDays = Math.max(1,
                ChronoUnit.DAYS.between(requestedStart, requestedEnd) + 1);
        long completedDays = lastProcessedDate == null
                ? 0
                : ChronoUnit.DAYS.between(
                        requestedStart, lastProcessedDate) + 1;
        double completedPercent = switch (status) {
            case "START" -> 0.0;
            case "DONE" -> 100.0;
            default -> Math.max(0, Math.min(100,
                    completedDays * 100.0 / totalDays));
        };
        long elapsedSeconds = Duration.ofNanos(
                System.nanoTime() - startedAtNanos).toSeconds();
        return String.format(Locale.ROOT,
                "BT %s | %s | %s -> %s | %.1f%% | %d frames | %ds",
                status, strategy, lastProcessedDate, requestedEnd,
                completedPercent, processedFrames, elapsedSeconds);
    }
}
