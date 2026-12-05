package com.notify.security;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.security.access.AccessDeniedException;

public enum Role {
    EMPLOYEE,
    MANAGER,
    CLIENT;

    public String authority() {
        return "ROLE_" + name();
    }

    /** Highest role first, so a user with several roles is shown with the one that grants the most access. */
    private static final List<Role> BY_ACCESS = List.of(MANAGER, EMPLOYEE, CLIENT);

    public static Role of(Authentication authentication) {
        for (Role role : BY_ACCESS) {
            if (authentication.getAuthorities().stream()
                    .anyMatch(authority -> authority.getAuthority().equals(role.authority()))) {
                return role;
            }
        }
        throw new AccessDeniedException("Authenticated user has no supported role");
    }
}
