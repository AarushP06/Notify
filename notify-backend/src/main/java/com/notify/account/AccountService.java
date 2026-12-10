package com.notify.account;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.notify.account.IdentityProviderGateway.EmailAlreadyUsedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manage User Accounts (NTF-3, US-01.6, UC-05 scenarios 1 and 2): managers create staff accounts
 * and change them. Each change is saved in Notify, sent to Auth0 and written to the activity
 * history in one transaction: if Auth0 refuses or cannot be reached, nothing is saved (E2).
 */
@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    private final UserAccountRepository accounts;
    private final ActivityLogService activityLog;
    private final IdentityProviderGateway identityProvider;
    private final Clock clock;

    @Autowired
    public AccountService(UserAccountRepository accounts, ActivityLogService activityLog,
                          IdentityProviderGateway identityProvider) {
        this(accounts, activityLog, identityProvider, Clock.systemUTC());
    }

    AccountService(UserAccountRepository accounts, ActivityLogService activityLog,
                   IdentityProviderGateway identityProvider, Clock clock) {
        this.accounts = accounts;
        this.activityLog = activityLog;
        this.identityProvider = identityProvider;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<UserAccount> list() {
        return accounts.findAllByOrderByFullNameAsc();
    }

    @Transactional(readOnly = true)
    public UserAccount get(UUID id) {
        return accounts.findById(id).orElseThrow(() -> new AccountNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public List<ActivityEntry> history(UUID id) {
        get(id);
        return activityLog.history(id);
    }

    /** Scenario 1: the account is created Active with its role, and the change is logged. */
    @Transactional
    public UserAccount create(AccountRequest request, String performedBy) {
        String email = request.normalizedEmail();
        if (accounts.existsByEmail(email)) {
            throw new EmailAlreadyUsedException();
        }
        Instant now = clock.instant();
        String fullName = request.normalizedFullName();
        String subject = identityProvider.createUser(email, fullName, request.role());
        var account = new UserAccount(UUID.randomUUID(), subject, fullName, email, request.role(),
                request.language(), request.permissionsOrEmpty(), now);
        try {
            accounts.saveAndFlush(account);
            activityLog.record(account.getId(), ActivityLogService.ACCOUNT_CREATED,
                    "Created as " + request.role() + " (" + email + ")", performedBy, now);
            return account;
        } catch (RuntimeException exception) {
            // Rolling back does not undo Auth0. Only the Auth0 user ID is logged, never the email.
            log.error("Orphaned Auth0 user {}: login created but the Notify account was not saved. "
                    + "Delete this user in Auth0 (User Management > Users).", subject, exception);
            throw exception;
        }
    }

    /** Scenario 2: new details, role and permissions are saved; Auth0 gets the new role for the next sign-in. */
    @Transactional
    public UserAccount update(UUID id, AccountRequest request, String performedBy) {
        UserAccount account = get(id);
        String email = request.normalizedEmail();
        if (accounts.existsByEmailAndIdNot(email, id)) {
            throw new EmailAlreadyUsedException();
        }
        Instant now = clock.instant();
        var previousRole = account.getRole();
        List<String> changes = describeChanges(account, request);

        account.updateDetails(request.normalizedFullName(), email, request.language(), now);
        account.changeRole(request.role(), now);
        account.setPermissions(request.permissionsOrEmpty());
        accounts.saveAndFlush(account);

        if (previousRole != request.role()) {
            activityLog.record(id, ActivityLogService.ROLE_CHANGED,
                    "Role changed from " + previousRole + " to " + request.role(), performedBy, now);
        }
        if (!changes.isEmpty()) {
            activityLog.record(id, ActivityLogService.ACCOUNT_UPDATED,
                    "Changed " + String.join(", ", changes), performedBy, now);
        }
        // Last, so a failure here rolls back the row and the history together (E2).
        identityProvider.updateUser(account.getAuthSubject(), email, account.getFullName(), request.role());
        return account;
    }

    private static List<String> describeChanges(UserAccount account, AccountRequest request) {
        List<String> changes = new ArrayList<>();
        if (!account.getFullName().equals(request.normalizedFullName())) changes.add("full name");
        if (!account.getEmail().equalsIgnoreCase(request.normalizedEmail())) changes.add("email");
        if (account.getLanguage() != request.language()) changes.add("language");
        if (!account.getPermissions().equals(Set.copyOf(request.permissionsOrEmpty()))) changes.add("permissions");
        return changes;
    }

    public static class AccountNotFoundException extends RuntimeException {
        public AccountNotFoundException(UUID id) {
            super("No account " + id);
        }
    }
}
