package com.notify.client;

import java.time.Duration;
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
 * Creates Auth0 database users with Auth0's public sign-up endpoint
 * ({@code POST https://{domain}/dbconnections/signup}). It only needs the SPA's public client ID,
 * so no secret is stored. Auth0 hashes and keeps the password; Notify never stores it.
 */
@Component
public class Auth0IdentityProvider implements IdentityProvider {

    private static final Logger log = LoggerFactory.getLogger(Auth0IdentityProvider.class);

    private final RestClient restClient;
    private final String clientId;
    private final String connection;

    @Autowired
    public Auth0IdentityProvider(@Value("${notify.auth0.domain:}") String domain,
                                 @Value("${notify.auth0.client-id:}") String clientId,
                                 @Value("${notify.auth0.connection:Username-Password-Authentication}") String connection) {
        this(RestClient.builder().requestFactory(timeouts()), domain, clientId, connection);
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        return requestFactory;
    }

    /** Tests pass a builder bound to a mock server. */
    Auth0IdentityProvider(RestClient.Builder restClientBuilder, String domain, String clientId, String connection) {
        this.restClient = domain.isBlank() ? null : restClientBuilder
                .baseUrl("https://" + domain)
                .build();
        this.clientId = clientId;
        this.connection = connection;
    }

    @Override
    public String createUser(String email, String password, String firstName, String lastName) {
        if (restClient == null || clientId.isBlank()) {
            throw new IdentityProviderUnavailableException("Auth0 is not configured", null);
        }
        try {
            SignupResponse response = restClient.post()
                    .uri("/dbconnections/signup")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "client_id", clientId,
                            "connection", connection,
                            "email", email,
                            "password", password,
                            "given_name", firstName,
                            "family_name", lastName,
                            "name", firstName + " " + lastName))
                    .retrieve()
                    .body(SignupResponse.class);
            if (response == null || response._id() == null || response._id().isBlank()) {
                throw new IdentityProviderUnavailableException("Auth0 returned no user ID", null);
            }
            return "auth0|" + response._id();
        } catch (HttpClientErrorException.BadRequest | HttpClientErrorException.Conflict exception) {
            throw rejection(exception);
        } catch (RestClientException exception) {
            // Provider bodies/messages can echo confidential registration input.
            log.warn("Auth0 sign-up failed (provider unavailable)");
            throw new IdentityProviderUnavailableException("Auth0 sign-up failed", exception);
        }
    }

    private SignupRejectedException rejection(HttpClientErrorException exception) {
        String body = exception.getResponseBodyAsString();
        if (body.contains("invalid_password") || body.contains("PasswordStrengthError")
                || body.contains("PasswordDictionaryError") || body.contains("PasswordNoUserInfoError")) {
            return new SignupRejectedException("password",
                    "This password is too weak. Use at least 8 characters, with uppercase, lowercase and a number.");
        }
        if (body.contains("invalid_signup") || body.contains("user_exists")) {
            // Auth0 deliberately does not say whether the email exists, to protect privacy.
            return new SignupRejectedException("email",
                    "We could not create an account with this email. If you already have one, sign in.");
        }
        log.warn("Auth0 rejected a sign-up (unrecognized provider response)");
        return new SignupRejectedException("email", "We could not create an account with these details.");
    }

    record SignupResponse(String _id) {
    }
}
