package com.notify.collection;

import java.time.Instant;
import java.time.LocalTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** NTF-48: the daily time notices are collected. There is only one schedule (id 1). */
@Entity
@Table(name = "collection_schedule")
public class CollectionSchedule {

    static final short ID = 1;

    @Id
    private Short id;

    /** Time of day in notify.timezone, to the minute. */
    @Column(name = "run_time", nullable = false)
    private LocalTime runTime;

    @Column(name = "saved_by", nullable = false)
    private String savedBy;

    @Column(name = "saved_at", nullable = false)
    private Instant savedAt;

    protected CollectionSchedule() {
    }

    CollectionSchedule(LocalTime runTime, String savedBy, Instant savedAt) {
        this.id = ID;
        change(runTime, savedBy, savedAt);
    }

    void change(LocalTime runTime, String savedBy, Instant savedAt) {
        this.runTime = runTime.withSecond(0).withNano(0);
        this.savedBy = savedBy;
        this.savedAt = savedAt;
    }

    public LocalTime getRunTime() {
        return runTime;
    }

    public String getSavedBy() {
        return savedBy;
    }

    public Instant getSavedAt() {
        return savedAt;
    }
}
