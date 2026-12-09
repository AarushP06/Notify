package com.notify.transfer;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One saved transfer destination. Rows are never changed: saving a new destination adds a row. */
@Entity
@Table(name = "transfer_destination")
public class TransferDestination {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40, updatable = false)
    private TransferTeam team;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private DeliveryMethod method;

    @Column(nullable = false, length = 254, updatable = false)
    private String address;

    @Column(name = "saved_by", nullable = false, updatable = false)
    private String savedBy;

    @Column(name = "saved_at", nullable = false, updatable = false)
    private Instant savedAt;

    protected TransferDestination() {
    }

    public TransferDestination(TransferTeam team, DeliveryMethod method, String address, String savedBy, Instant savedAt) {
        this.team = team;
        this.method = method;
        this.address = address;
        this.savedBy = savedBy;
        this.savedAt = savedAt;
    }

    public Long getId() {
        return id;
    }

    public TransferTeam getTeam() {
        return team;
    }

    public DeliveryMethod getMethod() {
        return method;
    }

    public String getAddress() {
        return address;
    }

    public String getSavedBy() {
        return savedBy;
    }

    public Instant getSavedAt() {
        return savedAt;
    }
}
