package com.notify.match;

import java.time.Instant;
import java.util.UUID;
import com.notify.notice.ObituaryNotice;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A scored candidate; decisions do not close an investigation or change its score. */
@Entity
@Table(name = "candidate_match")
public class CandidateMatch {
    public enum Status { PENDING, CONFIRMED, DISMISSED }

    @Id
    private UUID id;
    @Column(name = "case_number", nullable = false)
    private long caseNumber;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "obituary_notice_id", nullable = false)
    private ObituaryNotice notice;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_record_id", nullable = false)
    private ClientRecord client;
    @Column(nullable = false)
    private int score;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status;
    @Column(name = "assigned_to")
    private UUID assignedTo;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "decided_at")
    private Instant decidedAt;
    @Column(name = "decided_by", length = 255)
    private String decidedBy;
    @Column(name = "decision_reason", length = 500)
    private String decisionReason;

    protected CandidateMatch() { }

    public CandidateMatch(UUID id, long caseNumber, ObituaryNotice notice, ClientRecord client,
                          int score, UUID assignedTo, Instant createdAt) {
        this.id = id;
        this.caseNumber = caseNumber;
        this.notice = notice;
        this.client = client;
        this.score = score;
        this.status = Status.PENDING;
        this.assignedTo = assignedTo;
        this.createdAt = createdAt;
    }

    public void decide(MatchDecision.Decision decision, String reason, String by, Instant at) {
        if (status != Status.PENDING) throw new MatchAlreadyDecidedException();
        status = switch (decision) {
            case SAME_PERSON -> Status.CONFIRMED;
            case DIFFERENT_PERSON -> Status.DISMISSED;
            case NOT_SURE -> Status.PENDING;
        };
        decidedAt = at;
        decidedBy = by;
        decisionReason = reason;
    }

    public UUID getId() { return id; }
    public long getCaseNumber() { return caseNumber; }
    public ObituaryNotice getNotice() { return notice; }
    public ClientRecord getClient() { return client; }
    public int getScore() { return score; }
    public Status getStatus() { return status; }
    public UUID getAssignedTo() { return assignedTo; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDecidedAt() { return decidedAt; }
    public String getDecidedBy() { return decidedBy; }
    public String getDecisionReason() { return decisionReason; }
}
