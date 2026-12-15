package com.notify.signin;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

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
 * NTF-57: signs a user in with the email and password typed on Notify's own sign-in page, so the
 * browser is never sent to Auth0's hosted login page. Auth0 still checks the password and issues the
 * same access token (with the same roles claim) as before.
 *
 * <p>Uses Auth0's password grant with a realm ({@code http://auth0.com/oauth/grant-type/password-realm}),
 * so the database connection is named on each request. The "Password" grant type must be enabled on
 * the Auth0 application ({@code AUTH0_CLIENT_ID}).
 *
 * <p>The password passes through Notify only for this one request: it is never stored, and never
 * written to logs or error messages. Only Auth0's error code is logged.
 *
 * <p><b>Real client IP:</b> when a confidential Auth0 application is configured
 * ({@code AUTH0_SIGNIN_CLIENT_ID} and {@code AUTH0_SIGNIN_CLIENT_SECRET}, with "Trust Token Endpoint IP
 * Header" turned on in Auth0), the request is authenticated with that application and sends the
 * person's IP address in the {@code auth0-forwarded-for} header. Auth0's brute-force protection then
 * counts attempts per real IP instead of treating everyone as the Notify server. Without it, the
 * public SPA client is used and Auth0 sees the server's IP ({@link SignInAttemptLimiter} still applies).
 */
@Component
public class Auth0SignInGateway {

    static final String PASSWORD_REALM_GRANT = "http://auth0.com/oauth/grant-type/password-realm";
    static final String FORWARDED_FOR_HEADER = "auth0-forwarded-for";

    private static final Logger log = LoggerFactory.getLogger(Auth0SignInGateway.class);

    private final RestClient restClient;
    private final String clientId;
    private final String clientSecret;
    private final String audience;
    private final String connection;

    @Autowired
    public Auth0SignInGateway(@Value("${notify.auth0.domain:}") String domain,
                              @Value("${notify.auth0.client-id:}") String spaClientId,
                              @Value("${notify.auth0.sign-in.client-id:}") String confidentialClientId,
                              @Value("${notify.auth0.sign-in.client-secret:}") String confidentialClientSecret,
                              @Value("${spring.security.oauth2.resourceserver.jwt.audiences:}") String audience,
                              @Value("${notify.auth0.connection:Username-Password-Authentication}") String connection,
                              @Value("${notify.auth0.sign-in.base-url:}") String baseUrl,
                              @Value("${notify.auth0.sign-in.allow-insecure-base-url:false}") boolean allowInsecureBaseUrl) {
        this(RestClient.builder().requestFactory(timeouts()), signInBaseUrl(domain, baseUrl, allowInsecureBaseUrl),
                confidentialClientId.isBlank() || confidentialClientSecret.isBlank() ? spaClientId : confidentialClientId,
                confidentialClientId.isBlank() ? "" : confidentialClientSecret, audience, connection);
    }

    /**
     * Where passwords are sent: https://{domain}, unless the E2E-only base-url override is set. The override is
     * refused at startup unless it is https, or plain http is explicitly allowed for the test stack, so a mistake
     * in production can never send real passwords somewhere unencrypted.
     */
    static String signInBaseUrl(String domain, String override, boolean allowInsecure) {
        if (override.isBlank()) return domain.isBlank() ? "" : "https://" + domain;
        String scheme;
        try {
            URI uri = URI.create(override.trim());
            scheme = uri.getScheme() == null || uri.getHost() == null ? "" : uri.getScheme().toLowerCase();
        } catch (IllegalArgumentException exception) {
            scheme = "";
        }
        if (!scheme.equals("https") && !(scheme.equals("http") && allowInsecure)) {
            throw new IllegalStateException("AUTH0_SIGNIN_BASE_URL must be an https:// address (plain http:// is "
                    + "only allowed in the E2E test stack with AUTH0_SIGNIN_ALLOW_INSECURE_BASE_URL=true).");
        }
        log.warn("AUTH0_SIGNIN_BASE_URL is set: passwords are sent to {} instead of Auth0. This is for E2E tests "
                + "only and must never be set in production.", override.trim());
        return override.trim();
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        return requestFactory;
    }

    /**
     * Tests pass a builder bound to a mock server. {@code baseUrl} is Auth0's address (https://{domain}), empty when
     * Auth0 is not configured. An empty {@code clientSecret} means the public SPA client.
     */
    Auth0SignInGateway(RestClient.Builder restClientBuilder, String baseUrl, String clientId, String clientSecret,
                       String audience, String connection) {
        this.restClient = baseUrl.isBlank() ? null : restClientBuilder.baseUrl(baseUrl).build();
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.audience = audience;
        this.connection = connection;
    }

    /** True when sign-ins carry the person's real IP to Auth0 (confidential application configured). */
    public boolean forwardsClientIp() {
        return !clientSecret.isBlank();
    }

    /**
     * Returns Auth0's access token for these credentials, or throws a {@link SignInException}.
     * {@code clientIp} is the person's IP address, sent to Auth0 only with a confidential application.
     */
    public SignInResponse signIn(String email, String password, String clientIp) {
        if (restClient == null || clientId.isBlank()) {
            throw new SignInException(SignInException.Reason.UNAVAILABLE);
        }
        Map<String, String> body = new LinkedHashMap<>();
        body.put("grant_type", PASSWORD_REALM_GRANT);
        body.put("client_id", clientId);
        body.put("realm", connection);
        body.put("audience", audience);
        body.put("scope", "openid");
        body.put("username", email);
        body.put("password", password);
        if (forwardsClientIp()) body.put("client_secret", clientSecret);
        try {
            TokenResponse token = restClient.post()
                    .uri("/oauth/token")
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(headers -> {
                        if (forwardsClientIp() && clientIp != null && !clientIp.isBlank()) {
                            headers.set(FORWARDED_FOR_HEADER, clientIp);
                        }
                    })
                    .body(body)
                    .retrieve()
                    .body(TokenResponse.class);
            if (token == null || token.access_token() == null || token.access_token().isBlank()) {
                log.warn("Auth0 sign-in returned no access token");
                throw new SignInException(SignInException.Reason.UNAVAILABLE);
            }
            return new SignInResponse(token.access_token(), token.expires_in());
        } catch (HttpClientErrorException exception) {
            throw rejection(exception);
        } catch (RestClientException exception) {
            log.warn("Auth0 sign-in failed (provider unavailable)");
            throw new SignInException(SignInException.Reason.UNAVAILABLE);
        }
    }

    private static SignInException rejection(HttpClientErrorException exception) {
        ErrorResponse error = null;
        try {
            error = exception.getResponseBodyAs(ErrorResponse.class);
        } catch (RuntimeException ignored) {
            // Not JSON: handled as an unknown error below.
        }
        String code = error == null || error.error() == null ? "" : error.error();
        switch (code) {
            case "invalid_grant", "invalid_user_password":
                // Auth0 does not say whether the email or the password was wrong, and neither do we.
                return new SignInException(SignInException.Reason.WRONG_CREDENTIALS);
            case "unauthorized":
                return new SignInException(SignInException.Reason.BLOCKED);
            case "too_many_attempts":
                return new SignInException(SignInException.Reason.TOO_MANY_ATTEMPTS);
            case "access_denied":
                // An Auth0 Action refused the sign-in (api.access.deny), e.g. a suspended account.
                log.info("Auth0 refused a sign-in through a post-login Action");
                return new SignInException(SignInException.Reason.DENIED);
            case "mfa_required":
                log.info("Auth0 requires multi-factor authentication for a sign-in; Notify's page does not support it");
                return new SignInException(SignInException.Reason.MFA_REQUIRED);
            default:
                // e.g. unauthorized_client: the Password grant is not enabled on the Auth0 application.
                log.warn("Auth0 refused the sign-in request (status {}, error {})",
                        exception.getStatusCode().value(), code.isBlank() ? "unknown" : code);
                return new SignInException(SignInException.Reason.UNAVAILABLE);
        }
    }

    record TokenResponse(String access_token, Long expires_in) {
    }

    record ErrorResponse(String error) {
    }
}
