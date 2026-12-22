// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.time.temporal.TemporalAdjusters;
import java.util.Optional;
import java.util.Set;

/**
 * Reproducible Cboe regular-session calendar for the locally modeled SPXW/XSP
 * history. The backtest intentionally models only the 09:30-16:00 window used
 * by its imported data, shortened to 13:00 on half-day sessions.
 */
public final class CboeSessionCalendar {

    public static final LocalTime REGULAR_OPEN = LocalTime.of(9, 30);
    public static final LocalTime REGULAR_CLOSE = LocalTime.of(16, 0);
    public static final LocalTime EARLY_CLOSE = LocalTime.of(13, 0);

    private static final Set<LocalDate> SPECIAL_CLOSURES = Set.of(
            LocalDate.of(2018, 12, 5),
            LocalDate.of(2025, 1, 9)
    );

    private CboeSessionCalendar() {
    }

    public static Optional<Session> session(LocalDate date) {
        if (isClosed(date)) {
            return Optional.empty();
        }
        return Optional.of(new Session(
                REGULAR_OPEN,
                isEarlyClose(date) ? EARLY_CLOSE : REGULAR_CLOSE
        ));
    }

    public static LocalTime closeTime(LocalDate date) {
        return session(date)
                .orElseThrow(() -> new IllegalArgumentException(
                        "No Cboe regular session exists on " + date))
                .close();
    }

    public static LocalDate previousSessionDate(LocalDate date) {
        LocalDate candidate = date.minusDays(1);
        while (session(candidate).isEmpty()) {
            candidate = candidate.minusDays(1);
        }
        return candidate;
    }

    private static boolean isClosed(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY
                || SPECIAL_CLOSURES.contains(date)) {
            return true;
        }
        int year = date.getYear();
        return date.equals(observedNewYearsDay(year))
                || date.equals(observedNewYearsDay(year + 1))
                || date.equals(nthWeekday(year, Month.JANUARY,
                        DayOfWeek.MONDAY, 3))
                || date.equals(nthWeekday(year, Month.FEBRUARY,
                        DayOfWeek.MONDAY, 3))
                || date.equals(easterSunday(year).minusDays(2))
                || date.equals(lastWeekday(year, Month.MAY,
                        DayOfWeek.MONDAY))
                || (year >= 2022 && date.equals(observed(
                        LocalDate.of(year, Month.JUNE, 19))))
                || date.equals(observed(
                        LocalDate.of(year, Month.JULY, 4)))
                || date.equals(nthWeekday(year, Month.SEPTEMBER,
                        DayOfWeek.MONDAY, 1))
                || date.equals(nthWeekday(year, Month.NOVEMBER,
                        DayOfWeek.THURSDAY, 4))
                || date.equals(observed(
                        LocalDate.of(year, Month.DECEMBER, 25)));
    }

    private static boolean isEarlyClose(LocalDate date) {
        int year = date.getYear();
        LocalDate thanksgiving = nthWeekday(
                year, Month.NOVEMBER, DayOfWeek.THURSDAY, 4);
        if (date.equals(thanksgiving.plusDays(1))) {
            return true;
        }
        if (date.equals(LocalDate.of(year, Month.JULY, 3))) {
            DayOfWeek day = date.getDayOfWeek();
            return day != DayOfWeek.FRIDAY
                    && day != DayOfWeek.SATURDAY
                    && day != DayOfWeek.SUNDAY;
        }
        return date.equals(LocalDate.of(year, Month.DECEMBER, 24))
                && date.getDayOfWeek() != DayOfWeek.FRIDAY
                && date.getDayOfWeek() != DayOfWeek.SATURDAY
                && date.getDayOfWeek() != DayOfWeek.SUNDAY;
    }

    private static LocalDate observedNewYearsDay(int holidayYear) {
        LocalDate holiday = LocalDate.of(holidayYear, Month.JANUARY, 1);
        if (holiday.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return holiday.plusDays(1);
        }
        // Cboe does not move a Saturday New Year's closure into the prior year.
        return holiday;
    }

    private static LocalDate observed(LocalDate holiday) {
        return switch (holiday.getDayOfWeek()) {
            case SATURDAY -> holiday.minusDays(1);
            case SUNDAY -> holiday.plusDays(1);
            default -> holiday;
        };
    }

    private static LocalDate nthWeekday(
            int year,
            Month month,
            DayOfWeek day,
            int ordinal
    ) {
        return LocalDate.of(year, month, 1)
                .with(TemporalAdjusters.dayOfWeekInMonth(ordinal, day));
    }

    private static LocalDate lastWeekday(
            int year,
            Month month,
            DayOfWeek day
    ) {
        return LocalDate.of(year, month, 1)
                .with(TemporalAdjusters.lastInMonth(day));
    }

    private static LocalDate easterSunday(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(year, month, day);
    }

    public record Session(LocalTime open, LocalTime close) {
    }
}
