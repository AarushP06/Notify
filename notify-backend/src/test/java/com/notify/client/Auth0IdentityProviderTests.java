package com.notify.client;

import com.notify.client.IdentityProvider.IdentityProviderUnavailableException;
import com.notify.client.IdentityProvider.SignupRejectedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** How Auth0's sign-up responses are translated (responses shaped like Auth0's real ones). */
@ExtendWith(OutputCaptureExtension.class)
class Auth0IdentityProviderTests {

    private static final String PASSWORD = java.util.UUID.randomUUID() + "Aa1";
    private MockRestServiceServer auth0;
    private Auth0IdentityProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        auth0 = MockRestServiceServer.bindTo(builder).build();
        provider = new Auth0IdentityProvider(builder, "tenant.ca.auth0.com", "spa-client-id",
                "Username-Password-Authentication");
    }

    @Test
    void createsTheUserAndReturnsTheTokenSubject() {
        auth0.expect(requestTo("https://tenant.ca.auth0.com/dbconnections/signup"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"client_id": "spa-client-id", "connection": "Username-Password-Authentication",
                         "email": "alex@example.test", "password": "%s",
                         "given_name": "Alex", "family_name": "Tremblay"}
                        """.formatted(PASSWORD)))
                .andRespond(withSuccess("""
                        {"_id": "6750aa11", "email_verified": false, "email": "alex@example.test"}
                        """, MediaType.APPLICATION_JSON));

        assertThat(provider.createUser("alex@example.test", PASSWORD, "Alex", "Tremblay"))
                .isEqualTo("auth0|6750aa11");
        auth0.verify();
    }

    @Test
    void weakPasswordIsReportedOnThePasswordField() {
        auth0.expect(requestTo("https://tenant.ca.auth0.com/dbconnections/signup"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body("""
                        {"name": "PasswordStrengthError", "message": "Password is too weak",
                         "code": "invalid_password", "statusCode": 400}
                        """));

        assertThatThrownBy(() -> provider.createUser("a@example.test", PASSWORD, "A", "B"))
                .isInstanceOfSatisfying(SignupRejectedException.class,
                        rejected -> assertThat(rejected.field()).isEqualTo("password"));
    }

    @Test
    void existingEmailIsReportedOnTheEmailField() {
        auth0.expect(requestTo("https://tenant.ca.auth0.com/dbconnections/signup"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body("""
                        {"name": "BadRequestError", "code": "invalid_signup", "description": "Invalid sign up",
                         "statusCode": 400}
                        """));

        assertThatThrownBy(() -> provider.createUser("a@example.test", PASSWORD, "A", "B"))
                .isInstanceOfSatisfying(SignupRejectedException.class,
                        rejected -> assertThat(rejected.field()).isEqualTo("email"));
    }

    @Test
    void auth0ErrorsAreReportedAsUnavailable() {
        auth0.expect(requestTo("https://tenant.ca.auth0.com/dbconnections/signup")).andRespond(withServerError());

        assertThatThrownBy(() -> provider.createUser("a@example.test", PASSWORD, "A", "B"))
                .isInstanceOf(IdentityProviderUnavailableException.class);
    }

    @Test
    void missingConfigurationIsReportedAsUnavailable() {
        var unconfigured = new Auth0IdentityProvider(RestClient.builder(), "", "", "Username-Password-Authentication");
        assertThatThrownBy(() -> unconfigured.createUser("a@example.test", PASSWORD, "A", "B"))
                .isInstanceOf(IdentityProviderUnavailableException.class);
    }

    @Test
    void providerErrorsNeverLogEchoedCredentials(CapturedOutput output) {
        String marker = java.util.UUID.randomUUID().toString();
        auth0.expect(requestTo("https://tenant.ca.auth0.com/dbconnections/signup"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body(marker));
        assertThatThrownBy(() -> provider.createUser("a@example.test", marker, "A", "B"))
                .isInstanceOf(SignupRejectedException.class);
        assertThat(output.getAll().contains(marker)).isFalse();
    }

    @Test
    void unavailableProviderNeverLogsItsResponseBody(CapturedOutput output) {
        String marker = java.util.UUID.randomUUID().toString();
        auth0.expect(requestTo("https://tenant.ca.auth0.com/dbconnections/signup"))
                .andRespond(withServerError().body(marker));
        assertThatThrownBy(() -> provider.createUser("a@example.test", marker, "A", "B"))
                .isInstanceOf(IdentityProviderUnavailableException.class);
        assertThat(output.getAll().contains(marker)).isFalse();
    }
}
