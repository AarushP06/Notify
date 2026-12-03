package com.notify.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("dev")
public record DevUser(@Value("${notify.dev-user.name}") String name,
                      @Value("${notify.dev-user.role}") Role role) {
}
