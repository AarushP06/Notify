package com.notify.notice;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** NTF-44: one collected public obituary notice. Notices are collected, never edited here. */
@Entity
@Table(name = "obituary_notice")
public class ObituaryNotice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "full_name", nullable = false, length = 200, updatable = false)
    private String fullName;

    /** Filled by the database from full_name (see the NTF-44 migration). */
    @Column(name = "search_name", length = 200, insertable = false, updatable = false)
    private String searchName;

    @Column(name = "birth_year", updatable = false)
    private Integer birthYear;

    @Column(name = "birth_date", updatable = false)
    private LocalDate birthDate;

    @Column(name = "spouse_name", length = 200, updatable = false)
    private String spouseName;

    @Column(name = "death_date", nullable = false, updatable = false)
    private LocalDate deathDate;

    @Column(length = 120, updatable = false)
    private String city;

    @Column(nullable = false, length = 120, updatable = false)
    private String newspaper;

    @Column(name = "published_on", nullable = false, updatable = false)
    private LocalDate publishedOn;

    @Column(name = "notice_text", nullable = false, length = 20000, updatable = false)
    private String noticeText;

    @Column(name = "source_url", length = 500, updatable = false)
    private String sourceUrl;

    @Column(name = "collected_at", nullable = false, updatable = false)
    private Instant collectedAt;

    /** NTF-48: the source the notice was collected from; null for notices added another way. */
    @Column(name = "source_id", updatable = false)
    private Long sourceId;

    /** NTF-48: the collection run that collected the notice; null for notices added another way. */
    @Column(name = "collection_run_id", updatable = false)
    private Long collectionRunId;

    protected ObituaryNotice() {
    }

    public ObituaryNotice(String fullName, Integer birthYear, LocalDate deathDate, String city, String newspaper,
                          LocalDate publishedOn, String noticeText, String sourceUrl, Instant collectedAt) {
        this(fullName, birthYear, null, deathDate, city, null, newspaper, publishedOn,
                noticeText, sourceUrl, collectedAt);
    }

    public ObituaryNotice(String fullName, Integer birthYear, LocalDate birthDate, LocalDate deathDate,
                          String city, String spouseName, String newspaper, LocalDate publishedOn,
                          String noticeText, String sourceUrl, Instant collectedAt) {
        this.fullName = fullName;
        this.birthYear = birthYear;
        this.birthDate = birthDate;
        this.deathDate = deathDate;
        this.city = city;
        this.spouseName = spouseName;
        this.newspaper = newspaper;
        this.publishedOn = publishedOn;
        this.noticeText = noticeText;
        this.sourceUrl = sourceUrl;
        this.collectedAt = collectedAt;
    }

    /** NTF-48: a notice collected from an obituary source. */
    public ObituaryNotice(String fullName, Integer birthYear, LocalDate deathDate, String city, String newspaper,
                          LocalDate publishedOn, String noticeText, String sourceUrl, Instant collectedAt,
                          Long sourceId, Long collectionRunId) {
        this(fullName, birthYear, deathDate, city, newspaper, publishedOn, noticeText, sourceUrl, collectedAt);
        this.sourceId = sourceId;
        this.collectionRunId = collectionRunId;
    }

    public Long getId() {
        return id;
    }

    public String getFullName() {
        return fullName;
    }

    public String getSearchName() {
        return searchName;
    }

    public Integer getBirthYear() {
        return birthYear;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public String getSpouseName() {
        return spouseName;
    }

    public LocalDate getDeathDate() {
        return deathDate;
    }

    public String getCity() {
        return city;
    }

    public String getNewspaper() {
        return newspaper;
    }

    public LocalDate getPublishedOn() {
        return publishedOn;
    }

    public String getNoticeText() {
        return noticeText;
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public Instant getCollectedAt() {
        return collectedAt;
    }

    public Long getSourceId() {
        return sourceId;
    }

    public Long getCollectionRunId() {
        return collectionRunId;
    }
}
