package com.notify.client;

import java.util.UUID;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Stands in for Auth0 in the E2E test stack, so client registration can run end to end without
 * creating real Auth0 users. It needs both the {@code dev} profile and
 * {@code notify.dev-identity-provider.enabled=true}; the normal stack always uses Auth0.
 * The password is never kept: each call just returns a new, unique subject.
 */
@Component
@Primary
@Profile("dev")
@ConditionalOnBooleanProperty("notify.dev-identity-provider.enabled")
public class DevIdentityProvider implements IdentityProvider {

    private static final Logger log = LoggerFactory.getLogger(DevIdentityProvider.class);

    @PostConstruct
    void warnActive() {
        log.warn("DEV IDENTITY PROVIDER ACTIVE – registrations do not reach Auth0; test use only");
    }

    @Override
    public String createUser(String email, String password, String firstName, String lastName) {
        return "auth0|dev-" + UUID.randomUUID();
    }
}
