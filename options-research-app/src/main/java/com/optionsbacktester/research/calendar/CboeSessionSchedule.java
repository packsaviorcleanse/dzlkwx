package com.optionsbacktester.research.calendar;

import com.optionsbacktester.domain.ExpirationCutoff;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.NavigableMap;

public final class CboeSessionSchedule {

    private final NavigableMap<LocalDate, CboeOptionSession> sessions;

    CboeSessionSchedule(NavigableMap<LocalDate, CboeOptionSession> sessions) {
        this.sessions = java.util.Collections.unmodifiableNavigableMap(sessions);
    }

    public CboeOptionSession required(LocalDate date) {
        CboeOptionSession session = sessions.get(date);
        if (session == null) {
            throw new IllegalArgumentException(
                    "Cboe session calendar is missing " + date
                            + "; import the requested calendar range");
        }
        return session;
    }

    public LocalTime requiredClose(LocalDate date) {
        CboeOptionSession session = required(date);
        if (!session.isOpen()) {
            throw new IllegalArgumentException(
                    "No Cboe option session exists on " + date);
        }
        return session.close();
    }

    public ExpirationCutoff expirationCutoff(LocalDate nominalExpiration) {
        CboeOptionSession nominalSession = required(nominalExpiration);
        LocalDate effectiveDate = nominalSession.isOpen()
                ? nominalExpiration
                : previousOpenDate(nominalExpiration);
        return new ExpirationCutoff(
                effectiveDate,
                required(effectiveDate).close());
    }

    public LocalDate previousOpenDate(LocalDate date) {
        var entry = sessions.lowerEntry(date);
        while (entry != null && !entry.getValue().isOpen()) {
            entry = sessions.lowerEntry(entry.getKey());
        }
        if (entry == null) {
            throw new IllegalArgumentException(
                    "Cboe session calendar has no open session before " + date
                            + "; import at least seven preceding calendar days");
        }
        return entry.getKey();
    }
}
