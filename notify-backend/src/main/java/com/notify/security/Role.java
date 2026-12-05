package com.notify.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.access.AccessDeniedException;

public enum Role {
    EMPLOYEE,
    MANAGER,
    CLIENT;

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
        throw new AccessDeniedException("Authenticated user has no supported role");
    }
}
