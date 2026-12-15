package com.notify.investigation;

import java.time.Instant;
import java.util.UUID;

import com.notify.match.CandidateMatch;

/** One row of the Investigations list (UC-10, Figure 65). {@code id} is the case's candidate match ID. */
public record InvestigationSummary(
        UUID id,
        long caseNumber,
        String clientName,
        String policyNumber,
        int score,
        CandidateMatch.Status matchStatus,
        ReviewStatus status,
        Outcome outcome,
        Instant createdAt) {
}
