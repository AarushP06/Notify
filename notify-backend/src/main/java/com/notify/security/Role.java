package com.notify.security;

import org.springframework.security.core.Authentication;

public enum Role {
    EMPLOYEE,
    MANAGER;

    public String authority() {
        return "ROLE_" + name();
    }

    public static Role of(Authentication authentication) {
        for (Role role : values()) {
            if (authentication.getAuthorities().stream()
                    .anyMatch(authority -> authority.getAuthority().equals(role.authority()))) {
                return role;
            }
        }
        throw new IllegalStateException("Authenticated user has no supported role");
    }
}
