package com.notify.account;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import com.notify.security.Role;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/**
 * A staff member's Notify account (UC-05 aggregate root). Every change goes through its methods,
 * so the role, permissions and details are always changed in one place.
 */
@Entity
@Table(name = "user_account")
public class UserAccount {

    @Id
    private UUID id;

    @Column(name = "auth_subject", nullable = false, unique = true, updatable = false)
    private String authSubject;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(nullable = false, length = 254)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 2)
    private Language language;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_account_permission", joinColumns = @JoinColumn(name = "user_account_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "permission", nullable = false, length = 30)
    private Set<Permission> permissions = EnumSet.noneOf(Permission.class);

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserAccount() {
    }

    public UserAccount(UUID id, String authSubject, String fullName, String email, Role role, Language language,
                       Set<Permission> permissions, Instant now) {
        this.id = id;
        this.authSubject = authSubject;
        this.fullName = fullName;
        this.email = email;
        this.role = role;
        this.language = language;
        setPermissions(permissions);
        this.active = true;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateDetails(String fullName, String email, Language language, Instant now) {
        this.fullName = fullName;
        this.email = email;
        this.language = language;
        this.updatedAt = now;
    }

    public void changeRole(Role role, Instant now) {
        this.role = role;
        this.updatedAt = now;
    }

    public void setPermissions(Set<Permission> permissions) {
        this.permissions.clear();
        if (permissions != null) this.permissions.addAll(permissions);
    }

    public UUID getId() {
        return id;
    }

    public String getAuthSubject() {
        return authSubject;
    }

    public String getFullName() {
        return fullName;
    }

    public String getEmail() {
        return email;
    }

    public Role getRole() {
        return role;
    }

    public Language getLanguage() {
        return language;
    }

    public Set<Permission> getPermissions() {
        return permissions.isEmpty() ? EnumSet.noneOf(Permission.class) : EnumSet.copyOf(permissions);
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public enum Language { EN, FR }

    /** Extra rights a manager can give an account (the three checkboxes of the account form). */
    public enum Permission { CLOSE_CASES, GENERATE_REPORTS, APPROVE_TRANSFERS }
}
