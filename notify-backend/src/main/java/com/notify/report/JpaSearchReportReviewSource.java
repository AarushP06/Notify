package com.notify.report;

import java.time.Instant;
import com.notify.match.MatchDecisionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class JpaSearchReportReviewSource implements SearchReportReviewSource {
    private final MatchDecisionRepository decisions;

    JpaSearchReportReviewSource(MatchDecisionRepository decisions) {
        this.decisions = decisions;
    }

    @Override
    @Transactional(readOnly = true)
    public ReviewBatch read(String subject, Instant start, Instant end) {
        var reviews = decisions.reportDecisions(subject, start, end).stream()
                .map(d -> new Review(d.getId().toString(), d.getMatch().getId().toString(),
                        d.getMatch().getClient().getId().toString(), d.getDecidedAt(), d.getDecision().name()))
                .toList();
        return new ReviewBatch(true, reviews);
    }
}
