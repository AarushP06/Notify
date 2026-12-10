package com.notify.account;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.notify.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Staff logins through the Auth0 Management API, with a machine-to-machine application
 * (client credentials). Its client secret comes from the environment ({@code AUTH0_MGMT_CLIENT_SECRET}),
 * never from the repository. The M2M application needs the scopes {@code create:users} and
 * {@code update:users}.
 *
 * <p>New users get a random password that nobody knows, then Auth0 emails them a link to choose
 * their own ({@code /dbconnections/change_password}), so Notify never sees a staff password.
 *
 * <p>Local development without Auth0: set {@code notify.auth0.management.offline=true} (the dev
 * profile does). Logins are then only simulated and logged.
 */
@Component
public class Auth0ManagementGateway implements IdentityProviderGateway {

    private static final Logger log = LoggerFactory.getLogger(Auth0ManagementGateway.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RestClient restClient;
    private final String clientId;
    private final String clientSecret;
    private final String spaClientId;
    private final String connection;
    private final String domain;
    private final boolean offline;

    private String accessToken;
    private Instant accessTokenExpiry = Instant.MIN;

    @Autowired
    public Auth0ManagementGateway(@Value("${notify.auth0.domain:}") String domain,
                                  @Value("${notify.auth0.management.client-id:}") String clientId,
                                  @Value("${notify.auth0.management.client-secret:}") String clientSecret,
                                  @Value("${notify.auth0.client-id:}") String spaClientId,
                                  @Value("${notify.auth0.connection:Username-Password-Authentication}") String connection,
                                  @Value("${notify.auth0.management.offline:false}") boolean offline) {
        this(RestClient.builder().requestFactory(timeouts()), domain, clientId, clientSecret, spaClientId, connection, offline);
    }

    /** Tests pass a builder bound to a mock server. */
    Auth0ManagementGateway(RestClient.Builder restClientBuilder, String domain, String clientId, String clientSecret,
                           String spaClientId, String connection, boolean offline) {
        this.domain = domain;
        this.restClient = domain.isBlank() ? null : restClientBuilder.baseUrl("https://" + domain).build();
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.spaClientId = spaClientId;
        this.connection = connection;
        this.offline = offline;
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        return requestFactory;
    }

    private boolean configured() {
        return restClient != null && !clientId.isBlank() && !clientSecret.isBlank();
    }

    @Override
    public String createUser(String email, String fullName, Role role) {
        if (!configured()) {
            return offlineOrFail("dev|" + UUID.randomUUID());
        }
        try {
            CreatedUser created = restClient.post()
                    .uri("/api/v2/users")
                    .headers(headers -> headers.setBearerAuth(managementToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "connection", connection,
                            "email", email,
                            "name", fullName,
                            "password", unguessablePassword(),
                            "email_verified", false,
                            "verify_email", false,
                            "app_metadata", Map.of("roles", List.of(role.name()))))
                    .retrieve()
                    .body(CreatedUser.class);
            if (created == null || created.user_id() == null || created.user_id().isBlank()) {
                throw new IdentityProviderUnavailableException("Auth0 returned no user ID", null);
            }
            sendSetPasswordEmail(email, created.user_id());
            return created.user_id();
        } catch (HttpClientErrorException.Conflict exception) {
            throw new EmailAlreadyUsedException();
        } catch (RestClientException exception) {
            log.warn("Auth0 could not create a staff user: {}", exception.getMessage());
            throw new IdentityProviderUnavailableException("Auth0 user creation failed", exception);
        }
    }

    @Override
    public void updateUser(String authSubject, String email, String fullName, Role role) {
        if (!configured()) {
            offlineOrFail(authSubject);
            return;
        }
        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("email", email);
        changes.put("name", fullName);
        changes.put("app_metadata", Map.of("roles", List.of(role.name())));
        try {
            restClient.patch()
                    .uri("/api/v2/users/{id}", authSubject)
                    .headers(headers -> headers.setBearerAuth(managementToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(changes)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.Conflict exception) {
            throw new EmailAlreadyUsedException();
        } catch (RestClientException exception) {
            log.warn("Auth0 could not update staff user {}: {}", authSubject, exception.getMessage());
            throw new IdentityProviderUnavailableException("Auth0 user update failed", exception);
        }
    }

    /** The invitation: Auth0 emails the user a link to choose a password. */
    private void sendSetPasswordEmail(String email, String userId) {
        try {
            restClient.post()
                    .uri("/dbconnections/change_password")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("client_id", spaClientId, "email", email, "connection", connection))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException exception) {
            // The login exists; the manager can send a reset later (UC-05 scenario 4).
            log.warn("Auth0 user {} was created but the set-password email failed: {}", userId, exception.getMessage());
        }
    }

    private synchronized String managementToken() {
        if (accessToken != null && Instant.now().isBefore(accessTokenExpiry)) {
            return accessToken;
        }
        TokenResponse token = restClient.post()
                .uri("/oauth/token")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "grant_type", "client_credentials",
                        "client_id", clientId,
                        "client_secret", clientSecret,
                        "audience", "https://" + domain + "/api/v2/"))
                .retrieve()
                .body(TokenResponse.class);
        if (token == null || token.access_token() == null) {
            throw new IdentityProviderUnavailableException("Auth0 returned no management token", null);
        }
        accessToken = token.access_token();
        // Renew a minute early so a token never expires during a request.
        accessTokenExpiry = Instant.now().plusSeconds(Math.max(0, token.expires_in() - 60));
        return accessToken;
    }

    private String offlineOrFail(String subject) {
        if (!offline) {
            throw new IdentityProviderUnavailableException("Auth0 management is not configured", null);
        }
        log.warn("Auth0 management is not configured: staff login {} only simulated (local development)", subject);
        return subject;
    }

    private static String unguessablePassword() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        // Letters, digits and symbols, so it meets any Auth0 password policy.
        return "Aa1!" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    record CreatedUser(String user_id) {
    }

    record TokenResponse(String access_token, long expires_in) {
    }
}
