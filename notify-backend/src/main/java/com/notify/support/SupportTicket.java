package com.notify.support;

import java.time.Instant;

import com.notify.client.ClientAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

@Entity
@Table(name = "support_ticket")
public class SupportTicket {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Generated(event = EventType.INSERT)
    @Column(name = "ticket_number", nullable = false, unique = true, length = 24,
            insertable = false, updatable = false)
    // PostgreSQL computes the number; Hibernate reads it back after INSERT via @Generated.
    private String ticketNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_account_id", nullable = false, updatable = false)
    private ClientAccount client;

    @Column(nullable = false, length = 200, updatable = false)
    private String subject;

    @Column(nullable = false, length = 5000, updatable = false)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    // NTF-43: the ticket's life cycle and the client's notification.
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private SupportTicketStatus status;

    @Column(name = "last_activity_at", nullable = false)
    private Instant lastActivityAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "closed_by")
    private String closedBy;

    @Column(name = "client_unread", nullable = false)
    private boolean clientUnread;

    protected SupportTicket() { }

    SupportTicket(ClientAccount client, String subject, String description, Instant createdAt) {
        this.client = client;
        this.subject = subject;
        this.description = description;
        this.createdAt = createdAt;
        this.status = SupportTicketStatus.OPEN;
        this.lastActivityAt = createdAt;
    }

    /** NTF-43: a manager answered. The client is notified until they open the ticket. */
    void answer(Instant at) {
        if (status == SupportTicketStatus.CLOSED) {
            throw new SupportTicketStateException("This ticket is closed. It can no longer be answered.");
        }
        status = SupportTicketStatus.ANSWERED;
        lastActivityAt = at;
        clientUnread = true;
    }

    /** NTF-43: only an answered ticket is closed; it then leaves the open list. */
    void close(String by, Instant at) {
        if (status == SupportTicketStatus.CLOSED) {
            throw new SupportTicketStateException("This ticket is already closed.");
        }
        if (status != SupportTicketStatus.ANSWERED) {
            throw new SupportTicketStateException("Reply to the client before closing this ticket.");
        }
        status = SupportTicketStatus.CLOSED;
        closedAt = at;
        closedBy = by;
        lastActivityAt = at;
        clientUnread = true;
    }

    /** The client opened the ticket, so the notification is cleared. */
    void markSeenByClient() {
        clientUnread = false;
    }

    public Long getId() { return id; }
    public String getTicketNumber() { return ticketNumber; }
    public ClientAccount getClient() { return client; }
    public String getSubject() { return subject; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
    public SupportTicketStatus getStatus() { return status; }
    public Instant getLastActivityAt() { return lastActivityAt; }
    public Instant getClosedAt() { return closedAt; }
    public String getClosedBy() { return closedBy; }
    public boolean isClientUnread() { return clientUnread; }
}
