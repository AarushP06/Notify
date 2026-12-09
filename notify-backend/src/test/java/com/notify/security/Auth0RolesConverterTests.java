package com.notify.security;

import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.assertj.core.api.Assertions.assertThat;

class Auth0RolesConverterTests {

    private static final String CLAIM = "https://notify.local/roles";
    private final Auth0RolesConverter converter = new Auth0RolesConverter(CLAIM);

    private static Jwt.Builder token() {
        return Jwt.withTokenValue(java.util.UUID.randomUUID().toString()).header("alg", "RS256").subject("auth0|someone");
    }

    private List<String> rolesOf(Jwt jwt) {
        return Objects.requireNonNull(converter.convert(jwt), "converted roles must not be null").stream()
                .map(authority -> Objects.requireNonNull(authority.getAuthority(), "role authority must be a string"))
                .sorted().toList();
    }

    @Test
    void tokenWithoutRolesIsAClient() {
        assertThat(rolesOf(token().build())).containsExactly("ROLE_CLIENT");
    }

    @Test
    void staffRolesComeFromTheRolesClaim() {
        assertThat(rolesOf(token().claim(CLAIM, List.of("MANAGER")).build())).containsExactly("ROLE_MANAGER");
        assertThat(rolesOf(token().claim(CLAIM, List.of("employee")).build())).containsExactly("ROLE_EMPLOYEE");
    }

    @Test
    void rolesClaimWithoutAKnownRoleGivesNoRole() {
        assertThat(rolesOf(token().claim(CLAIM, List.of("MANGER")).build())).isEmpty();
        assertThat(rolesOf(token().claim(CLAIM, List.of()).build())).isEmpty();
        assertThat(rolesOf(token().claim(CLAIM, List.of("MANGER", "EMPLOYEE")).build())).containsExactly("ROLE_EMPLOYEE");
    }
}
