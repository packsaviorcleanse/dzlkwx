package com.optionsbacktester.research.calendar;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.TransactionStatus;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CboeSessionImportServiceTest {

    @TempDir
    Path rawDirectory;

    @Test
    @SuppressWarnings("unchecked")
    void persistsClosedAndEarlyCloseDatesWithAReproducibleArchive()
            throws Exception {
        CboeSessionRepository repository = mock(CboeSessionRepository.class);
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        doAnswer(invocation -> {
            java.util.function.Consumer<TransactionStatus> work =
                    invocation.getArgument(0);
            work.accept(null);
            return null;
        }).when(transactions).executeWithoutResult(any());
        when(repository.count(any(), any())).thenReturn(17L);
        Clock clock = Clock.fixed(
                Instant.parse("2026-08-08T00:00:00Z"), ZoneOffset.UTC);
        var importer = new CboeSessionImportService(
                repository, transactions, rawDirectory, clock);

        var result = importer.importSessions(new CboeSessionImportRequest(
                LocalDate.of(2025, 11, 26),
                LocalDate.of(2025, 11, 28)));

        var sessions = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(
                sessions.capture(),
                org.mockito.ArgumentMatchers.eq("CBOE_US_OPTIONS_V1"),
                org.mockito.ArgumentMatchers.eq(
                        "https://www.cboe.com/us/options/holidays/csv/"),
                org.mockito.ArgumentMatchers.eq(result.sha256()),
                org.mockito.ArgumentMatchers.eq(clock.instant()));
        List<CboeOptionSession> stored = sessions.getValue();
        assertThat(stored).hasSize(17);
        assertThat(stored).anySatisfy(session -> {
            assertThat(session.date()).isEqualTo(LocalDate.of(2025, 11, 27));
            assertThat(session.status()).isEqualTo(CboeSessionStatus.CLOSED);
        });
        assertThat(stored).anySatisfy(session -> {
            assertThat(session.date()).isEqualTo(LocalDate.of(2025, 11, 28));
            assertThat(session.status())
                    .isEqualTo(CboeSessionStatus.EARLY_CLOSE);
            assertThat(session.close().toString()).isEqualTo("13:00");
        });
        assertThat(Files.readString(rawDirectory.resolve(result.rawFilePath())))
                .contains("ruleset=CBOE_US_OPTIONS_V1")
                .contains("2025-11-28,EARLY_CLOSE,09:30,13:00");
    }
}
