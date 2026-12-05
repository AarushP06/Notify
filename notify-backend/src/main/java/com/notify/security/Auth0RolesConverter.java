package com.notify.security;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Gives an Auth0 access token its Notify role.
 *
 * <p>Staff roles come from the token's roles claim (a custom claim that an Auth0 Action adds,
 * e.g. {@code ["MANAGER"]}). Tokens are signed by Auth0, so the claim cannot be forged by the
 * user. A token without the claim is a client who registered through NTF-4. A token whose claim
 * lists no known role (e.g. a typo like {@code MANGER}) gets no role at all, so the API answers 403.
 *
 * <p>NTF-21 (staff sign-in through Auth0): add the Action that puts the roles in the token.
 */
final class Auth0RolesConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private final String rolesClaim;

    Auth0RolesConverter(String rolesClaim) {
        this.rolesClaim = rolesClaim;
    }

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        if (!jwt.hasClaim(rolesClaim)) {
            return List.of(new SimpleGrantedAuthority(Role.CLIENT.authority()));
        }
        List<String> claimed = jwt.getClaimAsStringList(rolesClaim);
        // Unknown role names are dropped; with none left the user has no access (403), not CLIENT.
        return claimed == null ? List.of() : Set.copyOf(claimed.stream()
                .map(Auth0RolesConverter::knownRole)
                .filter(role -> role != null)
                .map(role -> new SimpleGrantedAuthority(role.authority()))
                .toList());
    }

    private static Role knownRole(String name) {
        try {
            return Role.valueOf(name.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
