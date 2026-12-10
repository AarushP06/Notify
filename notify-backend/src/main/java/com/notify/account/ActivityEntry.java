package com.notify.account;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** One line of the activity history: who did what to which account, and when. Never changed. */
@Entity
@Immutable
@Table(name = "activity_log")
public class ActivityEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_account_id", nullable = false, updatable = false)
    private UUID userAccountId;

    @Column(nullable = false, length = 50, updatable = false)
    private String action;

    @Column(length = 500, updatable = false)
    private String details;

    @Column(name = "performed_by", nullable = false, updatable = false)
    private String performedBy;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected ActivityEntry() {
    }

    public ActivityEntry(UUID userAccountId, String action, String details, String performedBy, Instant occurredAt) {
        this.userAccountId = userAccountId;
        this.action = action;
        this.details = details;
        this.performedBy = performedBy;
        this.occurredAt = occurredAt;
    }

    public Long getId() {
        return id;
    }

    public UUID getUserAccountId() {
        return userAccountId;
    }

    public String getAction() {
        return action;
    }

    public String getDetails() {
        return details;
    }

    public String getPerformedBy() {
        return performedBy;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}
