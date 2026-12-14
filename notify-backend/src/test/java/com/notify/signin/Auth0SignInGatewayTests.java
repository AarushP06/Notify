package com.notify.signin;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** NTF-57: how Auth0's token endpoint responses are translated (shaped like Auth0's real ones). */
@ExtendWith(OutputCaptureExtension.class)
class Auth0SignInGatewayTests {

    private static final String PASSWORD = java.util.UUID.randomUUID() + "Aa1";
    private static final String TOKEN = java.util.UUID.randomUUID().toString();
    private static final String TOKEN_URL = "https://tenant.ca.auth0.com/oauth/token";
    private MockRestServiceServer auth0;
    private Auth0SignInGateway gateway;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        auth0 = MockRestServiceServer.bindTo(builder).build();
        gateway = new Auth0SignInGateway(builder, "tenant.ca.auth0.com", "spa-client-id",
                "https://api.notify.local", "Username-Password-Authentication");
    }

    @Test
    void returnsTheAccessTokenForValidCredentials() {
        auth0.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"grant_type": "http://auth0.com/oauth/grant-type/password-realm",
                         "client_id": "spa-client-id", "realm": "Username-Password-Authentication",
                         "audience": "https://api.notify.local", "scope": "openid",
                         "username": "marie.dubois@sunlife.com", "password": "%s"}
                        """.formatted(PASSWORD)))
                .andRespond(withSuccess("""
                        {"access_token": "%s",
                         "scope": "openid", "expires_in": 86400, "token_type": "Bearer"}
                        """.formatted(TOKEN), MediaType.APPLICATION_JSON));

        assertThat(gateway.signIn("marie.dubois@sunlife.com", PASSWORD))
                .isEqualTo(new SignInResponse(TOKEN, 86400L));
        auth0.verify();
    }

    @ParameterizedTest
    @CsvSource({
            "403, invalid_grant, WRONG_CREDENTIALS",
            "401, unauthorized, BLOCKED",
            "429, too_many_attempts, TOO_MANY_ATTEMPTS",
            "403, unauthorized_client, UNAVAILABLE",
            "403, mfa_required, UNAVAILABLE",
    })
    void translatesAuth0Errors(int status, String error, SignInException.Reason reason, CapturedOutput output) {
        auth0.expect(requestTo(TOKEN_URL))
                .andRespond(withStatus(HttpStatus.valueOf(status)).contentType(MediaType.APPLICATION_JSON).body("""
                        {"error": "%s", "error_description": "Wrong email or password."}
                        """.formatted(error)));

        assertThatThrownBy(() -> gateway.signIn("marie.dubois@sunlife.com", PASSWORD))
                .isInstanceOfSatisfying(SignInException.class, failed -> assertThat(failed.reason()).isEqualTo(reason))
                .hasMessageNotContaining(PASSWORD);
        assertThat(output).doesNotContain(PASSWORD);
    }

    @Test
    void auth0OutageIsUnavailableAndNeverLogsTheCredentials(CapturedOutput output) {
        auth0.expect(requestTo(TOKEN_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> gateway.signIn("marie.dubois@sunlife.com", PASSWORD))
                .isInstanceOfSatisfying(SignInException.class,
                        failed -> assertThat(failed.reason()).isEqualTo(SignInException.Reason.UNAVAILABLE));
        assertThat(output).doesNotContain(PASSWORD);
    }

    @Test
    void missingTokenIsUnavailable() {
        auth0.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.signIn("a@example.test", PASSWORD))
                .isInstanceOfSatisfying(SignInException.class,
                        failed -> assertThat(failed.reason()).isEqualTo(SignInException.Reason.UNAVAILABLE));
    }

    @Test
    void isUnavailableWhenAuth0IsNotConfigured() {
        var unconfigured = new Auth0SignInGateway(RestClient.builder(), "", "", "", "Username-Password-Authentication");

        assertThatThrownBy(() -> unconfigured.signIn("a@example.test", PASSWORD))
                .isInstanceOfSatisfying(SignInException.class,
                        failed -> assertThat(failed.reason()).isEqualTo(SignInException.Reason.UNAVAILABLE));
    }
}
