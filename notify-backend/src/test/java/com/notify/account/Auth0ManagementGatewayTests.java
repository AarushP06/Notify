package com.notify.account;

import java.util.UUID;

import com.notify.account.IdentityProviderGateway.EmailAlreadyUsedException;
import com.notify.account.IdentityProviderGateway.IdentityProviderUnavailableException;
import com.notify.security.Role;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** How staff logins are sent to the Auth0 Management API (responses shaped like Auth0's real ones). */
class Auth0ManagementGatewayTests {

    private static final String TENANT = "https://tenant.ca.auth0.com";

    // Generated per test run, so the repository holds no credential-like literals (NTF-5 secret scan).
    private final String clientSecret = UUID.randomUUID().toString();
    private final String managementToken = UUID.randomUUID().toString();

    private MockRestServiceServer auth0;

    private Auth0ManagementGateway gateway(boolean offline, String clientSecret) {
        RestClient.Builder builder = RestClient.builder();
        auth0 = MockRestServiceServer.bindTo(builder).build();
        return new Auth0ManagementGateway(builder, "tenant.ca.auth0.com", "m2m-client", clientSecret,
                "spa-client", "Username-Password-Authentication", offline);
    }

    private Auth0ManagementGateway configured() {
        return gateway(false, clientSecret);
    }

    private void expectToken(ExpectedCount count) {
        auth0.expect(count, requestTo(TENANT + "/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.grant_type").value("client_credentials"))
                .andExpect(jsonPath("$.client_id").value("m2m-client"))
                .andExpect(jsonPath("$.client_secret").value(clientSecret))
                .andExpect(jsonPath("$.audience").value("https://tenant.ca.auth0.com/api/v2/"))
                .andRespond(withSuccess("{\"%s\": \"%s\", \"token_type\": \"Bearer\", \"expires_in\": 86400}"
                        .formatted("access_token", managementToken), MediaType.APPLICATION_JSON));
    }

    @Test
    void createsTheUserWithItsRoleAndSendsTheSetPasswordEmail() {
        var gateway = configured();
        expectToken(ExpectedCount.once());
        auth0.expect(requestTo(TENANT + "/api/v2/users"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer " + managementToken))
                .andExpect(jsonPath("$.email").value("marie@sunlife.test"))
                .andExpect(jsonPath("$.name").value("Marie Dubois"))
                .andExpect(jsonPath("$.connection").value("Username-Password-Authentication"))
                .andExpect(jsonPath("$.app_metadata.roles[0]").value("EMPLOYEE"))
                .andExpect(jsonPath("$.password").isNotEmpty())
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("""
                        {"user_id": "auth0|6750bb22", "email": "marie@sunlife.test"}
                        """));
        auth0.expect(requestTo(TENANT + "/dbconnections/change_password"))
                .andExpect(content().json("""
                        {"client_id": "spa-client", "email": "marie@sunlife.test",
                         "connection": "Username-Password-Authentication"}
                        """))
                .andRespond(withSuccess("\"We've just sent you an email to reset your password.\"", MediaType.APPLICATION_JSON));

        assertThat(gateway.createUser("marie@sunlife.test", "Marie Dubois", Role.EMPLOYEE)).isEqualTo("auth0|6750bb22");
        auth0.verify();
    }

    @Test
    void updatesTheRoleSoTheNextTokenCarriesIt() {
        var gateway = configured();
        expectToken(ExpectedCount.once());
        auth0.expect(requestTo(TENANT + "/api/v2/users/auth0%7C6750bb22"))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(header("Authorization", "Bearer " + managementToken))
                .andExpect(content().json("""
                        {"email": "marie@sunlife.test", "name": "Marie Dubois", "app_metadata": {"roles": ["MANAGER"]}}
                        """))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        gateway.updateUser("auth0|6750bb22", "marie@sunlife.test", "Marie Dubois", Role.MANAGER);
        auth0.verify();
    }

    @Test
    void reusesTheManagementTokenUntilItExpires() {
        var gateway = configured();
        expectToken(ExpectedCount.once());
        auth0.expect(ExpectedCount.twice(), requestTo(TENANT + "/api/v2/users/auth0%7Cx"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        gateway.updateUser("auth0|x", "x@sunlife.test", "X", Role.EMPLOYEE);
        gateway.updateUser("auth0|x", "x@sunlife.test", "X", Role.MANAGER);
        auth0.verify();
    }

    @Test
    void existingAuth0UserIsReportedAsEmailAlreadyUsed() {
        var gateway = configured();
        expectToken(ExpectedCount.once());
        auth0.expect(requestTo(TENANT + "/api/v2/users"))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_JSON).body("""
                        {"statusCode": 409, "error": "Conflict", "message": "The user already exists.", "errorCode": "auth0_idp_error"}
                        """));

        assertThatThrownBy(() -> gateway.createUser("marie@sunlife.test", "Marie Dubois", Role.EMPLOYEE))
                .isInstanceOf(EmailAlreadyUsedException.class);
    }

    @Test
    void auth0OutageIsReportedAsUnavailable() {
        var gateway = configured();
        auth0.expect(requestTo(TENANT + "/oauth/token")).andRespond(withServerError());

        assertThatThrownBy(() -> gateway.createUser("marie@sunlife.test", "Marie Dubois", Role.EMPLOYEE))
                .isInstanceOf(IdentityProviderUnavailableException.class);
    }

    @Test
    void withoutCredentialsNothingIsSavedOutsideLocalDevelopment() {
        var gateway = gateway(false, "");
        assertThatThrownBy(() -> gateway.createUser("marie@sunlife.test", "Marie Dubois", Role.EMPLOYEE))
                .isInstanceOf(IdentityProviderUnavailableException.class);
        assertThatThrownBy(() -> gateway.updateUser("auth0|x", "x@sunlife.test", "X", Role.EMPLOYEE))
                .isInstanceOf(IdentityProviderUnavailableException.class);
    }

    @Test
    void offlineDevelopmentModeSimulatesTheLogin() {
        var gateway = gateway(true, "");
        assertThat(gateway.createUser("marie@sunlife.test", "Marie Dubois", Role.EMPLOYEE)).startsWith("dev|");
        gateway.updateUser("dev|123", "marie@sunlife.test", "Marie Dubois", Role.MANAGER);
        auth0.verify();
    }
}
