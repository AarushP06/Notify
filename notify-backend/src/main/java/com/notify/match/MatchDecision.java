package com.notify.match;

import java.time.Instant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** Append-only audit of every choice, including repeated NOT_SURE decisions. */
@Entity
@Immutable
@Table(name = "match_decision")
public class MatchDecision {
    public enum Decision { SAME_PERSON, DIFFERENT_PERSON, NOT_SURE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false)
    @JoinColumn(name = "candidate_match_id", nullable = false)
    private CandidateMatch match;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private Decision decision;
    @Column(length = 500, updatable = false)
    private String reason;
    @Column(name = "decided_at", nullable = false, updatable = false)
    private Instant decidedAt;
    @Column(name = "decided_by", nullable = false, length = 255, updatable = false)
    private String decidedBy;

    protected MatchDecision() { }

    public MatchDecision(CandidateMatch match, Decision decision, String reason, Instant decidedAt, String decidedBy) {
        this.match = match;
        this.decision = decision;
        this.reason = reason;
        this.decidedAt = decidedAt;
        this.decidedBy = decidedBy;
    }

    public Long getId() { return id; }
    public CandidateMatch getMatch() { return match; }
    public Decision getDecision() { return decision; }
    public String getReason() { return reason; }
    public Instant getDecidedAt() { return decidedAt; }
    public String getDecidedBy() { return decidedBy; }
}
