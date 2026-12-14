package com.notify.report;

import java.time.Instant;
import java.util.List;

/** NTF-46 integration boundary. Never infer a review from a potential match or notice view.
 * Implementations must batch-read recorded reviews, enforce subject ownership, and expose only
 * synthetic client references. Both the search and review must fall in the report period.
 */
public interface SearchReportReviewSource {
    ReviewBatch read(List<Long> searchIds, String subject, Instant start, Instant end);

    record Review(String reviewReference, long searchId, String matchReference, String syntheticClientReference,
                  Instant reviewedAt, String outcome) { }
    record ReviewBatch(boolean available, List<Review> reviews) { }
}
