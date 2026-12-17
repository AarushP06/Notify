package com.notify.support;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** NTF-43: a manager's reply on a support ticket. Replies are never edited. */
@Entity
@Table(name = "support_ticket_reply")
public class SupportTicketReply {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false, updatable = false)
    private SupportTicket ticket;

    @Column(nullable = false, length = 5000, updatable = false)
    private String message;

    @Column(name = "author_subject", nullable = false, updatable = false)
    private String authorSubject;

    @Column(name = "author_name", nullable = false, length = 200, updatable = false)
    private String authorName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SupportTicketReply() { }

    SupportTicketReply(SupportTicket ticket, String message, String authorSubject, String authorName,
                       Instant createdAt) {
        this.ticket = ticket;
        this.message = message;
        this.authorSubject = authorSubject;
        this.authorName = authorName;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public SupportTicket getTicket() { return ticket; }
    public String getMessage() { return message; }
    public String getAuthorSubject() { return authorSubject; }
    public String getAuthorName() { return authorName; }
    public Instant getCreatedAt() { return createdAt; }
}
