package com.notify.collection;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** NTF-48: what one source gave during a run, or why it failed. */
@Entity
@Table(name = "collection_run_source")
public class CollectionRunSource {

    static final int MAX_ERROR_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false, updatable = false)
    private Long runId;

    @Column(name = "source_id", nullable = false, updatable = false)
    private Long sourceId;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "ended_at", nullable = false, updatable = false)
    private Instant endedAt;

    @Column(name = "notices_collected", nullable = false, updatable = false)
    private int noticesCollected;

    @Column(length = MAX_ERROR_LENGTH, updatable = false)
    private String error;

    protected CollectionRunSource() {
    }

    CollectionRunSource(Long runId, Long sourceId, Instant startedAt, Instant endedAt, int noticesCollected,
                        String error) {
        this.runId = runId;
        this.sourceId = sourceId;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
        this.noticesCollected = noticesCollected;
        this.error = error;
    }

    public Long getRunId() {
        return runId;
    }

    public Long getSourceId() {
        return sourceId;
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

    public String getError() {
        return error;
    }
}
