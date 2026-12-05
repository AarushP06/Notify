package com.notify.client;

import java.time.Instant;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClientRegistrationService {

    private static final Logger log = LoggerFactory.getLogger(ClientRegistrationService.class);

    private final ClientAccountRepository repository;
    private final IdentityProvider identityProvider;

    public ClientRegistrationService(ClientAccountRepository repository, IdentityProvider identityProvider) {
        this.repository = repository;
        this.identityProvider = identityProvider;
    }

    @Transactional(readOnly = true)
    public Optional<ClientAccount> findByAuthSubject(String authSubject) {
        return repository.findByAuthSubject(authSubject);
    }

    /**
     * Creates the login in Auth0, then the Notify client account linked to it.
     * Validation happens before this call, so invalid details never reach Auth0.
     *
     * <p>Rolling back the database does not undo Auth0: if saving the account fails, the Auth0
     * login stays without a client account. Its user ID is logged so it can be deleted in Auth0
     * (User Management > Users), which lets the person register again.
     */
    @Transactional
    public ClientAccount register(ClientRegistrationRequest request) {
        String firstName = request.firstName().strip();
        String lastName = request.lastName().strip();
        String subject = identityProvider.createUser(
                request.email().strip(), request.password(), firstName, lastName);
        var account = new ClientAccount(subject, firstName, lastName, blankToNull(request.phoneNumber()), Instant.now());
        try {
            return repository.saveAndFlush(account);
        } catch (RuntimeException exception) {
            // Only the Auth0 user ID: no email, name or password in logs.
            log.error("Orphaned Auth0 user {}: login created but the client account was not saved. "
                    + "Delete this user in Auth0 so the person can register again.", subject, exception);
            throw exception;
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
