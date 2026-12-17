package com.notify.report;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record SearchReport(LocalDate startDate, LocalDate endDate, String timezone, boolean hasSearches,
                           List<Search> searches, List<Source> sourcesSearched, List<Notice> noticesFound,
                           boolean reviewsAvailable, List<SearchReportReviewSource.Review> matchesReviewed) {
    public record Search(long searchId, Instant executedAt, int totalFound, int listedNotices) { }
    public record Source(long searchId, String name, Instant searchedAt) { }
    public record Notice(long searchId, long noticeId, String fullName, String newspaper, LocalDate publishedOn) { }
}
