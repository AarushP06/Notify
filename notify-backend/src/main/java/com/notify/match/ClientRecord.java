package com.notify.match;

import java.time.LocalDate;
import java.util.UUID;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Sun Life policy client. Separate from client_account, which is a web-login identity. */
@Entity
@Table(name = "client_record")
public class ClientRecord {
    public enum PolicyStatus { ACTIVE, LAPSED }

    @Id
    private UUID id;
    @Column(name = "policy_number", nullable = false, unique = true, length = 30)
    private String policyNumber;
    @Column(name = "full_name", nullable = false, length = 200)
    private String fullName;
    @Column(name = "birth_date", nullable = false)
    private LocalDate birthDate;
    @Column(nullable = false, length = 120)
    private String city;
    @Column(name = "spouse_name", length = 200)
    private String spouseName;
    @Enumerated(EnumType.STRING)
    @Column(name = "policy_status", nullable = false, length = 10)
    private PolicyStatus policyStatus;
    @Column(name = "date_of_death")
    private LocalDate dateOfDeath;

    protected ClientRecord() { }

    public ClientRecord(UUID id, String policyNumber, String fullName, LocalDate birthDate, String city,
                        String spouseName, PolicyStatus policyStatus, LocalDate dateOfDeath) {
        this.id = id;
        this.policyNumber = policyNumber;
        this.fullName = fullName;
        this.birthDate = birthDate;
        this.city = city;
        this.spouseName = spouseName;
        this.policyStatus = policyStatus;
        this.dateOfDeath = dateOfDeath;
    }

    /** NTF-40: the client is confirmed deceased. A date already recorded is kept. */
    public void recordDeath(LocalDate date) {
        if (dateOfDeath == null) dateOfDeath = date;
    }

    /**
     * NTF-33: the transfer was rejected, so the death is no longer confirmed. Only the date NTF-40 recorded
     * for this case is removed; a different date recorded another way is kept.
     */
    public void clearRecordedDeath(LocalDate recorded) {
        if (recorded != null && recorded.equals(dateOfDeath)) dateOfDeath = null;
    }

    public UUID getId() { return id; }
    public String getPolicyNumber() { return policyNumber; }
    public String getFullName() { return fullName; }
    public LocalDate getBirthDate() { return birthDate; }
    public String getCity() { return city; }
    public String getSpouseName() { return spouseName; }
    public PolicyStatus getPolicyStatus() { return policyStatus; }
    public LocalDate getDateOfDeath() { return dateOfDeath; }
}
