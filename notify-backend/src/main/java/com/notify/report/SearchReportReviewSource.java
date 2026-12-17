package com.notify.report;

import java.time.Instant;
import java.util.List;

/** Recorded employee decisions in the report period, independent of notice search executions. */
public interface SearchReportReviewSource {
    ReviewBatch read(String subject, Instant start, Instant end);

    // Keep the existing client-reference field name for API compatibility; expose only the opaque record ID.
    record Review(String reviewReference, String matchReference, String syntheticClientReference,
                  Instant reviewedAt, String outcome) { }
    record ReviewBatch(boolean available, List<Review> reviews) { }
}
