package com.notify.collection;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** NTF-48: a newspaper or funeral-home feed that obituary notices are collected from. */
@Entity
@Table(name = "obituary_source")
public class ObituarySource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    /** HTTPS address of the source's notice feed (see HttpNoticeFeed for the format). */
    @Column(name = "feed_url", nullable = false, length = 500)
    private String feedUrl;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ObituarySource() {
    }

    public ObituarySource(String name, String feedUrl, boolean active, Instant createdAt) {
        this.name = name;
        this.feedUrl = feedUrl;
        this.active = active;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getFeedUrl() {
        return feedUrl;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
