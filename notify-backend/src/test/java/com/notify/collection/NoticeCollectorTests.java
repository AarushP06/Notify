package com.notify.collection;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import com.notify.notice.ObituaryNotice;
import com.notify.notice.ObituaryNoticeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** NTF-48 Scenario 1: a scheduled run collects new notices from each active source and is recorded. */
class NoticeCollectorTests {

    private static final Instant START = Instant.parse("2026-12-15T11:00:00Z");

    private final ObituarySourceRepository sources = mock(ObituarySourceRepository.class);
    private final CollectionRunRepository runs = mock(CollectionRunRepository.class);
    private final CollectionRunSourceRepository runSources = mock(CollectionRunSourceRepository.class);
    private final ObituaryNoticeRepository notices = mock(ObituaryNoticeRepository.class);
    private final NoticeFeed feed = mock(NoticeFeed.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final List<ObituaryNotice> storedNotices = new ArrayList<>();
    private final List<CollectionRunSource> sourceResults = new ArrayList<>();
    private NoticeCollector collector;

    /** Each reading moves one second forward, so the run has a real duration. */
    private static final class TickingClock extends Clock {
        private Instant now = START;

        @Override
        public ZoneId getZone() {
            return ZoneId.of("America/Toronto");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            Instant current = now;
            now = now.plus(Duration.ofSeconds(1));
            return current;
        }
    }

    @BeforeEach
    void setUp() {
        when(runs.save(any(CollectionRun.class))).thenAnswer(invocation -> {
            CollectionRun run = invocation.getArgument(0);
            if (run.getId() == null) {
                ReflectionTestUtils.setField(run, "id", 7L);
            }
            return run;
        });
        when(runSources.save(any(CollectionRunSource.class))).thenAnswer(invocation -> {
            sourceResults.add(invocation.getArgument(0));
            return invocation.getArgument(0);
        });
        when(notices.save(any(ObituaryNotice.class))).thenAnswer(invocation -> {
            storedNotices.add(invocation.getArgument(0));
            return invocation.getArgument(0);
        });
        when(notices.existsBySourceUrl(anyString())).thenAnswer(invocation ->
                storedNotices.stream().anyMatch(notice -> notice.getSourceUrl().equals(invocation.getArgument(0))));
        when(transaction.execute(any())).thenAnswer(invocation ->
                invocation.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
        collector = new NoticeCollector(sources, runs, runSources, notices, feed, transaction, new TickingClock());
    }

    private static ObituarySource source(long id, String name) {
        var source = new ObituarySource(name, "https://feeds.example.com/" + id, true, START);
        ReflectionTestUtils.setField(source, "id", id);
        return source;
    }

    private static CollectedNotice notice(String name, String url) {
        return new CollectedNotice(name, 1948, LocalDate.parse("2026-12-13"), "Laval", LocalDate.parse("2026-12-14"),
                name + " passed away on December 13, 2026.", url);
    }

    @Test
    void collectsNewNoticesFromEachActiveSourceAndRecordsTheRun() {
        var presse = source(1, "La Presse");
        var soleil = source(2, "Le Soleil");
        when(sources.findByActiveTrueOrderByNameAscIdAsc()).thenReturn(List.of(presse, soleil));
        when(feed.fetch(presse)).thenReturn(List.of(notice("Jean Tremblay", "https://lapresse.example.com/n/1"),
                notice("Hélène Côté", "https://lapresse.example.com/n/2")));
        when(feed.fetch(soleil)).thenReturn(List.of(notice("Pierre Bouchard", "https://lesoleil.example.com/n/9")));

        CollectionRun run = collector.collect().orElseThrow();

        assertThat(run.getStatus()).isEqualTo(CollectionRunStatus.COMPLETED);
        assertThat(run.getStartedAt()).isEqualTo(START);
        assertThat(run.getEndedAt()).isAfter(run.getStartedAt());
        assertThat(run.getNoticesCollected()).isEqualTo(3);
        assertThat(run.getSourcesFailed()).isZero();
        assertThat(storedNotices).extracting(ObituaryNotice::getFullName)
                .containsExactly("Jean Tremblay", "Hélène Côté", "Pierre Bouchard");
        assertThat(storedNotices).extracting(ObituaryNotice::getNewspaper)
                .containsExactly("La Presse", "La Presse", "Le Soleil");
        assertThat(storedNotices).extracting(ObituaryNotice::getSourceId).containsExactly(1L, 1L, 2L);
        assertThat(storedNotices).extracting(ObituaryNotice::getCollectionRunId).containsOnly(7L);
        assertThat(sourceResults).extracting(CollectionRunSource::getNoticesCollected).containsExactly(2, 1);
        assertThat(sourceResults).allSatisfy(result -> assertThat(result.getRunId()).isEqualTo(7L));
    }

    @Test
    void onlyNewNoticesAreCollected() {
        var presse = source(1, "La Presse");
        when(sources.findByActiveTrueOrderByNameAscIdAsc()).thenReturn(List.of(presse));
        when(feed.fetch(presse)).thenReturn(List.of(notice("Jean Tremblay", "https://lapresse.example.com/n/1")));
        collector.collect();

        when(feed.fetch(presse)).thenReturn(List.of(notice("Jean Tremblay", "https://lapresse.example.com/n/1"),
                notice("Jean Tremblay", "https://lapresse.example.com/n/1"),
                notice("Lise Morin", "https://lapresse.example.com/n/3")));
        CollectionRun second = collector.collect().orElseThrow();

        assertThat(second.getNoticesCollected()).isEqualTo(1);
        assertThat(storedNotices).extracting(ObituaryNotice::getFullName).containsExactly("Jean Tremblay", "Lise Morin");
    }

    @Test
    void incompleteNoticesAreSkipped() {
        var presse = source(1, "La Presse");
        when(sources.findByActiveTrueOrderByNameAscIdAsc()).thenReturn(List.of(presse));
        var noDeathDate = new CollectedNotice("No Date", null, null, null, LocalDate.parse("2026-12-14"), "Text.",
                "https://lapresse.example.com/n/4");
        var notHttps = notice("Plain Http", "http://lapresse.example.com/n/5");
        var noUrl = notice("No Address", null);
        when(feed.fetch(presse)).thenReturn(List.of(noDeathDate, notHttps, noUrl,
                notice("Lise Morin", "https://lapresse.example.com/n/6")));

        CollectionRun run = collector.collect().orElseThrow();

        assertThat(run.getNoticesCollected()).isEqualTo(1);
        assertThat(storedNotices).extracting(ObituaryNotice::getFullName).containsExactly("Lise Morin");
    }

    @Test
    void aFailingSourceIsRecordedAndTheOtherSourcesAreStillCollected() {
        var presse = source(1, "La Presse");
        var legacy = source(2, "Legacy.com");
        when(sources.findByActiveTrueOrderByNameAscIdAsc()).thenReturn(List.of(legacy, presse));
        when(feed.fetch(legacy)).thenThrow(new NoticeFeedException("The source could not be reached in time.", null));
        when(feed.fetch(presse)).thenReturn(List.of(notice("Jean Tremblay", "https://lapresse.example.com/n/1")));

        CollectionRun run = collector.collect().orElseThrow();

        assertThat(run.getStatus()).isEqualTo(CollectionRunStatus.COMPLETED_WITH_ERRORS);
        assertThat(run.getNoticesCollected()).isEqualTo(1);
        assertThat(run.getSourcesFailed()).isEqualTo(1);
        assertThat(sourceResults).extracting(CollectionRunSource::getError)
                .containsExactly("The source could not be reached in time.", null);
    }

    @Test
    void aRunWhereEverySourceFailsIsRecordedAsFailed() {
        var presse = source(1, "La Presse");
        when(sources.findByActiveTrueOrderByNameAscIdAsc()).thenReturn(List.of(presse));
        when(feed.fetch(presse)).thenThrow(new IllegalStateException("database password=secret"));

        CollectionRun run = collector.collect().orElseThrow();

        assertThat(run.getStatus()).isEqualTo(CollectionRunStatus.FAILED);
        assertThat(run.getEndedAt()).isNotNull();
        // Internal error details are not stored or shown to staff.
        assertThat(sourceResults).extracting(CollectionRunSource::getError)
                .containsExactly("The source's notices could not be saved.");
    }

    @Test
    void runsLeftRunningByARestartAreMarkedFailedWithAnEndTime() {
        var interrupted = new CollectionRun(START.minusSeconds(3600));
        when(runs.findByStatus(CollectionRunStatus.RUNNING)).thenReturn(List.of(interrupted));

        assertThat(collector.failInterruptedRuns()).isEqualTo(1);

        assertThat(interrupted.getStatus()).isEqualTo(CollectionRunStatus.FAILED);
        assertThat(interrupted.getEndedAt()).isEqualTo(START);
        verify(runs).saveAll(List.of(interrupted));
    }

    @Test
    void nothingChangesWhenNoRunWasInterrupted() {
        when(runs.findByStatus(CollectionRunStatus.RUNNING)).thenReturn(List.of());

        assertThat(collector.failInterruptedRuns()).isZero();
    }

    @Test
    void aRunWithoutActiveSourcesCompletesWithNoNotices() {
        when(sources.findByActiveTrueOrderByNameAscIdAsc()).thenReturn(List.of());

        CollectionRun run = collector.collect().orElseThrow();

        assertThat(run.getStatus()).isEqualTo(CollectionRunStatus.COMPLETED);
        assertThat(run.getNoticesCollected()).isZero();
    }
}
