package com.notify.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;

class RoleTests {

    @Test
    void userWithSeveralRolesIsShownWithTheHighest() {
        assertThat(Role.of(new TestingAuthenticationToken("u", null, "ROLE_EMPLOYEE", "ROLE_MANAGER")))
                .isEqualTo(Role.MANAGER);
        assertThat(Role.of(new TestingAuthenticationToken("u", null, "ROLE_CLIENT", "ROLE_EMPLOYEE")))
                .isEqualTo(Role.EMPLOYEE);
    }
}
