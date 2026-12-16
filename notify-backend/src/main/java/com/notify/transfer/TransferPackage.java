package com.notify.transfer;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.notify.investigation.EvidenceCheck;
import com.notify.investigation.ReviewRecord;
import com.notify.match.CandidateMatch;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

/**
 * NTF-38 (US-04.1): what the manager reviews before a death transfer. It copies the client details,
 * the obituary notice and the evidence when the employee prepares it, so later changes to those records
 * do not change what was sent for review. One package per case.
 */
@Entity
@Table(name = "transfer_package")
public class TransferPackage {

    /** NTF-33 adds approved and rejected. */
    public enum Status { PENDING_APPROVAL }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "candidate_match_id", nullable = false, updatable = false)
    private UUID caseId;

    @Column(name = "case_number", nullable = false, updatable = false)
    private long caseNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(name = "client_policy_number", nullable = false, updatable = false, length = 30)
    private String clientPolicyNumber;

    @Column(name = "client_full_name", nullable = false, updatable = false, length = 200)
    private String clientFullName;

    @Column(name = "client_birth_date", nullable = false, updatable = false)
    private LocalDate clientBirthDate;

    @Column(name = "client_city", nullable = false, updatable = false, length = 120)
    private String clientCity;

    @Column(name = "client_date_of_death", nullable = false, updatable = false)
    private LocalDate clientDateOfDeath;

    @Column(name = "notice_id", nullable = false, updatable = false)
    private Long noticeId;

    @Column(name = "notice_full_name", nullable = false, updatable = false, length = 200)
    private String noticeFullName;

    @Column(name = "notice_death_date", nullable = false, updatable = false)
    private LocalDate noticeDeathDate;

    @Column(name = "notice_newspaper", nullable = false, updatable = false, length = 120)
    private String noticeNewspaper;

    @Column(name = "notice_published_on", nullable = false, updatable = false)
    private LocalDate noticePublishedOn;

    @Column(name = "notice_source_url", updatable = false, length = 500)
    private String noticeSourceUrl;

    @Column(name = "closing_note", nullable = false, updatable = false, length = 1000)
    private String closingNote;

    @Column(name = "closed_by", nullable = false, updatable = false)
    private String closedBy;

    @Column(name = "closed_at", nullable = false, updatable = false)
    private Instant closedAt;

    /** Auth subject of the employee who prepared it. */
    @Column(name = "requested_by", nullable = false, updatable = false)
    private String requestedBy;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "transfer_package_evidence", joinColumns = @JoinColumn(name = "transfer_package_id"))
    @OrderColumn(name = "position")
    private List<Evidence> evidence = new ArrayList<>();

    protected TransferPackage() {
    }

    /**
     * A package for a case closed as death confirmed, sent to the managers for review.
     * The caller checks the case first (see {@link TransferPackageService#prepare}).
     */
    TransferPackage(CandidateMatch match, ReviewRecord review, List<EvidenceCheck> evidence, String requestedBy,
                    Instant now) {
        var client = match.getClient();
        var notice = match.getNotice();
        this.caseId = match.getId();
        this.caseNumber = match.getCaseNumber();
        this.status = Status.PENDING_APPROVAL;
        this.clientPolicyNumber = client.getPolicyNumber();
        this.clientFullName = client.getFullName();
        this.clientBirthDate = client.getBirthDate();
        this.clientCity = client.getCity();
        this.clientDateOfDeath = client.getDateOfDeath();
        this.noticeId = notice.getId();
        this.noticeFullName = notice.getFullName();
        this.noticeDeathDate = notice.getDeathDate();
        this.noticeNewspaper = notice.getNewspaper();
        this.noticePublishedOn = notice.getPublishedOn();
        this.noticeSourceUrl = notice.getSourceUrl();
        this.closingNote = review.getClosingNote();
        this.closedBy = review.getClosedBy();
        this.closedAt = review.getClosedAt();
        this.requestedBy = requestedBy;
        this.requestedAt = now;
        evidence.forEach(item -> this.evidence.add(new Evidence(item)));
    }

    public Long getId() { return id; }
    public UUID getCaseId() { return caseId; }
    public long getCaseNumber() { return caseNumber; }
    public Status getStatus() { return status; }
    public String getClientPolicyNumber() { return clientPolicyNumber; }
    public String getClientFullName() { return clientFullName; }
    public LocalDate getClientBirthDate() { return clientBirthDate; }
    public String getClientCity() { return clientCity; }
    public LocalDate getClientDateOfDeath() { return clientDateOfDeath; }
    public Long getNoticeId() { return noticeId; }
    public String getNoticeFullName() { return noticeFullName; }
    public LocalDate getNoticeDeathDate() { return noticeDeathDate; }
    public String getNoticeNewspaper() { return noticeNewspaper; }
    public LocalDate getNoticePublishedOn() { return noticePublishedOn; }
    public String getNoticeSourceUrl() { return noticeSourceUrl; }
    public String getClosingNote() { return closingNote; }
    public String getClosedBy() { return closedBy; }
    public Instant getClosedAt() { return closedAt; }
    public String getRequestedBy() { return requestedBy; }
    public Instant getRequestedAt() { return requestedAt; }
    public List<Evidence> getEvidence() { return List.copyOf(evidence); }

    /** One evidence item, as it was when the package was prepared. */
    @Embeddable
    public static class Evidence {

        @Enumerated(EnumType.STRING)
        @Column(nullable = false, length = 20)
        private EvidenceCheck.Kind kind;

        @Column(nullable = false, length = 2000)
        private String content;

        @Column(name = "added_by", nullable = false)
        private String addedBy;

        @Column(name = "added_at", nullable = false)
        private Instant addedAt;

        protected Evidence() {
        }

        Evidence(EvidenceCheck item) {
            this.kind = item.getKind();
            this.content = item.getContent();
            this.addedBy = item.getAddedBy();
            this.addedAt = item.getAddedAt();
        }

        public EvidenceCheck.Kind getKind() { return kind; }
        public String getContent() { return content; }
        public String getAddedBy() { return addedBy; }
        public Instant getAddedAt() { return addedAt; }
    }
}
