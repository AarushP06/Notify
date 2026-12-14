package com.notify.report;

import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SearchReportServiceTests {
    final RecordedSearchRepository repository = mock(RecordedSearchRepository.class);
    final SearchReportReviewSource reviews = mock(SearchReportReviewSource.class);
    final Clock clock = Clock.fixed(Instant.parse("2026-12-14T12:00:00Z"), ZoneId.of("America/Toronto"));
    final SearchReportService service = new SearchReportService(repository, reviews, clock);

    @Test void invalidRangesNeverQueryTheDatabaseOrReviewSource() {
        for (LocalDate[] range : List.of(new LocalDate[]{null, LocalDate.now(clock)},
                new LocalDate[]{LocalDate.now(clock), null},
                new LocalDate[]{LocalDate.parse("2026-12-12"), LocalDate.parse("2026-12-11")},
                new LocalDate[]{LocalDate.of(0, 1, 1), LocalDate.now(clock)},
                new LocalDate[]{LocalDate.now(clock), LocalDate.MAX})) {
            assertThatThrownBy(() -> service.generate(range[0], range[1], "staff"))
                    .isInstanceOf(ResponseStatusException.class);
        }
        verifyNoInteractions(repository, reviews);
    }

    @Test void dstSpringDayUses23HourCalendarBoundaries() { boundaries("2026-03-08", "2026-03-08T05:00:00Z", "2026-03-09T04:00:00Z"); }
    @Test void dstFallDayUses25HourCalendarBoundaries() { boundaries("2026-11-01", "2026-11-01T04:00:00Z", "2026-11-02T05:00:00Z"); }

    void boundaries(String day, String start, String end) {
        when(repository.reportIds(anyString(), any(), any(), any())).thenReturn(List.of());
        when(reviews.read(anyList(), anyString(), any(), any())).thenReturn(new SearchReportReviewSource.ReviewBatch(true, List.of()));
        assertThat(service.generate(LocalDate.parse(day), LocalDate.parse(day), "staff").hasSearches()).isFalse();
        verify(repository).reportIds(eq("staff"), eq(Instant.parse(start)), eq(Instant.parse(end)), any(Pageable.class));
        verify(repository, never()).reportRows(any());
    }

    @Test void reviewContractIncludesOnlyRecordedReviewsForSelectedSearchesWithinPeriodAndDeduplicates() {
        when(repository.reportIds(anyString(), any(), any(), any())).thenReturn(List.of(1L));
        var search = new RecordedSearch("staff", Instant.parse("2026-12-11T12:00:00Z"), "Fixture source", 0, List.of());
        org.springframework.test.util.ReflectionTestUtils.setField(search, "id", 1L);
        when(repository.reportRows(List.of(1L))).thenReturn(List.of(search));
        var included = review("review-1", 1, "2026-12-12T04:59:59Z");
        when(reviews.read(anyList(), anyString(), any(), any())).thenReturn(new SearchReportReviewSource.ReviewBatch(true,
                List.of(included, included, review("later-review", 1, "2026-12-12T05:00:00Z"),
                        review("earlier-review", 1, "2026-12-11T04:59:59Z"), review("unrelated", 2, "2026-12-11T12:00:00Z"))));
        var report = service.generate(LocalDate.parse("2026-12-11"), LocalDate.parse("2026-12-11"), "staff");
        assertThat(report.matchesReviewed()).containsExactly(included);
        assertThat(report.hasSearches()).isTrue();
        assertThat(report.noticesFound()).isEmpty();
        verify(reviews).read(List.of(1L), "staff", Instant.parse("2026-12-11T05:00:00Z"), Instant.parse("2026-12-12T05:00:00Z"));
    }

    @Test void oversizedReportFailsWithoutFetchingCollectionsOrSilentlyTruncating() {
        when(repository.reportIds(anyString(), any(), any(), any())).thenReturn(java.util.stream.LongStream.rangeClosed(1, 501).boxed().toList());
        assertThatThrownBy(() -> service.generate(LocalDate.parse("2026-12-11"), LocalDate.parse("2026-12-11"), "staff"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("422");
        verify(repository, never()).reportRows(any());
        verifyNoInteractions(reviews);
    }

    @Test void unavailableReviewSourceCannotSupplyPurportedReviews() {
        when(repository.reportIds(anyString(), any(), any(), any())).thenReturn(List.of());
        when(reviews.read(anyList(), anyString(), any(), any())).thenReturn(new SearchReportReviewSource.ReviewBatch(false,
                List.of(review("fake", 1, "2026-12-11T12:00:00Z"))));
        var report = service.generate(LocalDate.parse("2026-12-11"), LocalDate.parse("2026-12-11"), "staff");
        assertThat(report.matchesReviewed()).isEmpty();
        assertThat(report.reviewsAvailable()).isFalse();
    }

    private SearchReportReviewSource.Review review(String id, long search, String time) {
        return new SearchReportReviewSource.Review(id, search, "MATCH-SYNTHETIC", "SYNTHETIC-001", Instant.parse(time), "DISMISSED");
    }
}
