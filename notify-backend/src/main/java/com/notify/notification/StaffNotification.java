package com.notify.notification;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** NTF-33: a message for one staff member inside Notify (no email yet). */
@Entity
@Table(name = "staff_notification")
public class StaffNotification {

    public enum Kind { TRANSFER_APPROVED, TRANSFER_REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Auth subject of the staff member it is for. */
    @Column(nullable = false, updatable = false)
    private String recipient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private Kind kind;

    @Column(nullable = false, updatable = false, length = 1500)
    private String message;

    /** An app path to open, such as the case page. */
    @Column(updatable = false, length = 200)
    private String link;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "read_at")
    private Instant readAt;

    protected StaffNotification() {
    }

    StaffNotification(String recipient, Kind kind, String message, String link, Instant now) {
        this.recipient = recipient;
        this.kind = kind;
        this.message = message;
        this.link = link;
        this.createdAt = now;
    }

    void markRead(Instant now) {
        if (readAt == null) readAt = now;
    }

    public Long getId() { return id; }
    public String getRecipient() { return recipient; }
    public Kind getKind() { return kind; }
    public String getMessage() { return message; }
    public String getLink() { return link; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReadAt() { return readAt; }
}
