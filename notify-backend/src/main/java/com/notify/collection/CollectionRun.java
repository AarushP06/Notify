package com.notify.collection;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** NTF-48: one collection run, recorded with its start time, end time and number of notices. */
@Entity
@Table(name = "collection_run")
public class CollectionRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "notices_collected", nullable = false)
    private int noticesCollected;

    @Column(name = "sources_failed", nullable = false)
    private int sourcesFailed;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CollectionRunStatus status;

    protected CollectionRun() {
    }

    CollectionRun(Instant startedAt) {
        this.startedAt = startedAt;
        this.status = CollectionRunStatus.RUNNING;
    }

    /** Ends the run: failed when every source failed, otherwise completed (with errors if any failed). */
    void finish(Instant endedAt, int noticesCollected, int sourcesCollected, int sourcesFailed) {
        this.endedAt = endedAt;
        this.noticesCollected = noticesCollected;
        this.sourcesFailed = sourcesFailed;
        if (sourcesFailed == 0) {
            this.status = CollectionRunStatus.COMPLETED;
        } else if (sourcesCollected == 0) {
            this.status = CollectionRunStatus.FAILED;
        } else {
            this.status = CollectionRunStatus.COMPLETED_WITH_ERRORS;
        }
    }

    /**
     * Ends a run the application stopped in the middle of (crash or redeploy): it can no longer
     * finish, so it is recorded as failed.
     */
    void interrupt(Instant now) {
        this.endedAt = now.isBefore(startedAt) ? startedAt : now;
        this.status = CollectionRunStatus.FAILED;
    }

    public Long getId() {
        return id;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public int getNoticesCollected() {
        return noticesCollected;
    }

    public int getSourcesFailed() {
        return sourcesFailed;
    }

    public CollectionRunStatus getStatus() {
        return status;
    }
}
