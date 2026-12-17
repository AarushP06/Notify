package com.notify.report;

import java.time.LocalDate;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class RecordedNotice {
    @Column(name = "notice_id", nullable = false)
    private long noticeId;
    @Column(name = "full_name", nullable = false, length = 200)
    private String fullName;
    @Column(nullable = false, length = 120)
    private String newspaper;
    @Column(name = "published_on", nullable = false)
    private LocalDate publishedOn;

    protected RecordedNotice() { }

    public RecordedNotice(long noticeId, String fullName, String newspaper, LocalDate publishedOn) {
        this.noticeId = noticeId;
        this.fullName = fullName;
        this.newspaper = newspaper;
        this.publishedOn = publishedOn;
    }

    public long getNoticeId() { return noticeId; }
    public String getFullName() { return fullName; }
    public String getNewspaper() { return newspaper; }
    public LocalDate getPublishedOn() { return publishedOn; }
}
