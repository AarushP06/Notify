package com.notify.investigation;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/**
 * One piece of evidence or a note attached to a case (EvidenceCheck in UC-10).
 * NTF-47 (record evidence and notes) adds the API that creates them; NTF-40 only counts them.
 */
@Entity
@Immutable
@Table(name = "evidence_check")
public class EvidenceCheck {

    public enum Kind { NOTE, LINK, DOCUMENT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The NTF-46 case (candidate_match) the evidence belongs to. */
    @Column(name = "candidate_match_id", nullable = false, updatable = false)
    private UUID caseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private Kind kind;

    @Column(nullable = false, length = 2000, updatable = false)
    private String content;

    @Column(name = "added_by", nullable = false, updatable = false)
    private String addedBy;

    @Column(name = "added_at", nullable = false, updatable = false)
    private Instant addedAt;

    protected EvidenceCheck() {
    }

    public EvidenceCheck(UUID caseId, Kind kind, String content, String addedBy, Instant addedAt) {
        this.caseId = caseId;
        this.kind = kind;
        this.content = content;
        this.addedBy = addedBy;
        this.addedAt = addedAt;
    }

    public Long getId() {
        return id;
    }

    public UUID getCaseId() {
        return caseId;
    }

    public Kind getKind() {
        return kind;
    }

    public String getContent() {
        return content;
    }

    public String getAddedBy() {
        return addedBy;
    }

    public Instant getAddedAt() {
        return addedAt;
    }
}
