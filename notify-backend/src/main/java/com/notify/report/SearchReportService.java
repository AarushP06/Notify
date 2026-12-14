package com.notify.report;

import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SearchReportService {
    static final int MAX_SEARCHES = 500;
    private final RecordedSearchRepository repository;
    private final SearchReportReviewSource reviews;
    private final Clock clock;

    public SearchReportService(RecordedSearchRepository repository, SearchReportReviewSource reviews, Clock clock) {
        this.repository = repository;
        this.reviews = reviews;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public SearchReport generate(LocalDate startDate, LocalDate endDate, String subject) {
        // Supported HTML calendar dates. Validate before any repository calls, including plusDays overflow.
        if (startDate == null || endDate == null || startDate.getYear() < 1 || endDate.getYear() > 9999
                || startDate.isAfter(endDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid start date and end date in order.");
        }
        var start = startDate.atStartOfDay(clock.getZone()).toInstant();
        var end = endDate.plusDays(1).atStartOfDay(clock.getZone()).toInstant();
        var ids = repository.reportIds(subject, start, end, PageRequest.of(0, MAX_SEARCHES + 1));
        if (ids.size() > MAX_SEARCHES) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "This report contains too many searches. Choose a shorter date range.");
        }
        var rows = ids.isEmpty() ? List.<RecordedSearch>of() : repository.reportRows(ids);
        var batch = reviews.read(ids, subject, start, end);
        // Defend the report period and associations at the integration boundary; deterministic deduplication.
        var reviewed = batch.available() ? batch.reviews().stream()
                .filter(r -> ids.contains(r.searchId()) && !r.reviewedAt().isBefore(start) && r.reviewedAt().isBefore(end))
                .collect(java.util.stream.Collectors.toMap(SearchReportReviewSource.Review::reviewReference,
                        r -> r, (a, b) -> a)).values().stream()
                .sorted(Comparator.comparing(SearchReportReviewSource.Review::reviewedAt)
                        .thenComparing(SearchReportReviewSource.Review::reviewReference)).toList()
                : List.<SearchReportReviewSource.Review>of();
        return new SearchReport(startDate, endDate, clock.getZone().getId(), !rows.isEmpty(),
                rows.stream().map(s -> new SearchReport.Search(s.getId(), s.getExecutedAt(), s.getTotalFound(),
                        s.getNotices().size())).toList(),
                rows.stream().map(s -> new SearchReport.Source(s.getId(), s.getSource(), s.getExecutedAt())).toList(),
                rows.stream().flatMap(s -> s.getNotices().stream().map(n -> new SearchReport.Notice(s.getId(),
                        n.getNoticeId(), n.getFullName(), n.getNewspaper(), n.getPublishedOn()))).toList(),
                batch.available(), reviewed);
    }
}
