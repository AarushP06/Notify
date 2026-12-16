package com.notify.investigation;

import java.time.Instant;
import java.util.UUID;

import com.notify.match.CandidateMatch;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * How an investigation is resolved (the ReviewRecord aggregate of UC-10, Figure 61). An investigation is
 * an NTF-46 case (a {@link CandidateMatch}); this record shares its ID. The business rules for closing it
 * live here, so they hold whichever page or API calls them.
 */
@Entity
@Table(name = "review_record")
public class ReviewRecord {

    @Id
    @Column(name = "candidate_match_id")
    private UUID caseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReviewStatus status;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Outcome outcome;

    @Column(name = "closing_note", length = 1000)
    private String closingNote;

    /** Auth subject of the employee, like NTF-46's decided_by. */
    @Column(name = "closed_by")
    private String closedBy;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // Two employees closing the same case at once: the second save fails instead of overwriting.
    // A wrapper type, so a new record (version null) is inserted instead of merged.
    @Version
    private Long version;

    protected ReviewRecord() {
    }

    /** The review record of a case that has none yet: still in review. */
    public ReviewRecord(UUID caseId, Instant now) {
        this.caseId = caseId;
        this.status = ReviewStatus.IN_REVIEW;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * US-03.3: closes the investigation as death confirmed.
     *
     * @param matchStatus   the NTF-46 decision on the match; a dismissed match (different person) cannot
     *                      confirm the client's death
     * @param evidenceCount how many evidence items are attached; at least one is required (Scenario 2)
     * @throws AlreadyClosedException    if the case was already resolved (UC-10 exception 1.1)
     * @throws MatchDismissedException   if the match was dismissed as a different person
     * @throws EvidenceRequiredException if no evidence is attached; the case stays open
     */
    public void closeAsDeathConfirmed(CandidateMatch.Status matchStatus, long evidenceCount, String closingNote,
                                      String closedBy, Instant now) {
        if (status == ReviewStatus.CLOSED) {
            throw new AlreadyClosedException(outcome);
        }
        if (matchStatus == CandidateMatch.Status.DISMISSED) {
            throw new MatchDismissedException();
        }
        if (evidenceCount < 1) {
            throw new EvidenceRequiredException();
        }
        this.status = ReviewStatus.CLOSED;
        this.outcome = Outcome.DEATH_CONFIRMED;
        this.closingNote = closingNote;
        this.closedBy = closedBy;
        this.closedAt = now;
        this.updatedAt = now;
    }

    /**
     * NTF-33 (US-04.2 Scenario 2): a manager rejected the transfer, so the investigation is back in review.
     * The rejected package keeps the closing note, and the reason is in the case history.
     */
    public void reopen(Instant now) {
        this.status = ReviewStatus.IN_REVIEW;
        this.outcome = null;
        this.closingNote = null;
        this.closedBy = null;
        this.closedAt = null;
        this.updatedAt = now;
    }

    public boolean isOpen() {
        return status == ReviewStatus.IN_REVIEW;
    }

    public UUID getCaseId() {
        return caseId;
    }

    public ReviewStatus getStatus() {
        return status;
    }

    public Outcome getOutcome() {
        return outcome;
    }

    public String getClosingNote() {
        return closingNote;
    }

    public String getClosedBy() {
        return closedBy;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** UC-10 exception 1.1: the case was already resolved. */
    public static class AlreadyClosedException extends RuntimeException {
        private final Outcome outcome;

        AlreadyClosedException(Outcome outcome) {
            super("Investigation already closed as " + outcome);
            this.outcome = outcome;
        }

        public Outcome outcome() {
            return outcome;
        }
    }

    /** The employee decided in NTF-46 that the notice is about a different person. */
    public static class MatchDismissedException extends RuntimeException {
        MatchDismissedException() {
            super("The match was dismissed as a different person");
        }
    }

    /** US-03.3 Scenario 2: a death cannot be confirmed without evidence. */
    public static class EvidenceRequiredException extends RuntimeException {
        EvidenceRequiredException() {
            super("Evidence is required before confirming a death");
        }
    }
}
