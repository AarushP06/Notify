package com.notify.account;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.notify.account.UserAccount.Language;
import com.notify.account.UserAccount.Permission;
import com.notify.security.Role;

public record AccountResponse(UUID id, String fullName, String email, Role role, Language language,
                              List<Permission> permissions, String status, Instant createdAt, Instant updatedAt) {

    static AccountResponse from(UserAccount account) {
        return new AccountResponse(account.getId(), account.getFullName(), account.getEmail(), account.getRole(),
                account.getLanguage(), account.getPermissions().stream().sorted().toList(),
                account.isActive() ? "ACTIVE" : "SUSPENDED", account.getCreatedAt(), account.getUpdatedAt());
    }

    public record Activity(String action, String details, String performedBy, Instant occurredAt) {
        static Activity from(ActivityEntry entry) {
            return new Activity(entry.getAction(), entry.getDetails(), entry.getPerformedBy(), entry.getOccurredAt());
        }
    }
}
