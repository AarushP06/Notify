package com.notify.client;

import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClientRegistrationService {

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
     */
    @Transactional
    public ClientAccount register(ClientRegistrationRequest request) {
        String firstName = request.firstName().strip();
        String lastName = request.lastName().strip();
        String subject = identityProvider.createUser(
                request.email().strip(), request.password(), firstName, lastName);
        var account = new ClientAccount(subject, firstName, lastName, blankToNull(request.phoneNumber()), Instant.now());
        return repository.saveAndFlush(account);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
