package com.notify.security;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("dev")
public record DevUser(@Value("${notify.dev-user.name}") String name,
                      @Value("${notify.dev-user.role}") Role role) {
    private static final Logger log = LoggerFactory.getLogger(DevUser.class);

    @PostConstruct
    void warnActive() {
        log.warn("DEV USER ACTIVE – do not use outside local development");
    }
}
