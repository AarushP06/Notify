package com.notify.support;

import java.time.Instant;

import com.notify.client.ClientAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

    protected SupportTicket() { }

    SupportTicket(ClientAccount client, String subject, String description, Instant createdAt) {
        this.client = client;
        this.subject = subject;
        this.description = description;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public String getTicketNumber() { return ticketNumber; }
    public ClientAccount getClient() { return client; }
    public String getSubject() { return subject; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
}
