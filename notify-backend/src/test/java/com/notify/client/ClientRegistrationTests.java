package com.notify.client;

import com.notify.client.IdentityProvider.IdentityProviderUnavailableException;
import com.notify.client.IdentityProvider.SignupRejectedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NTF-4 acceptance criteria against a real PostgreSQL database. Auth0 is replaced by a mock
 * {@link IdentityProvider}; sign-in sends a bearer token that the mock {@link JwtDecoder} turns into
 * an Auth0 JWT whose "sub" is the created user ID (the real security rules and role mapping apply).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ClientRegistrationTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static final String PASSWORD = java.util.UUID.randomUUID() + "Aa1";
    private static final String VALID_DETAILS = """
            {"firstName": "  Alex ", "lastName": "Tremblay", "email": "alex@example.test",
             "password": "%s", "phoneNumber": "+1 514-555-0100"}
            """.formatted(PASSWORD);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClientAccountRepository repository;

    @MockitoBean
    private IdentityProvider identityProvider;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    /** Signs in as the Auth0 user {@code subject}, as the frontend does with an access token. */
    private RequestPostProcessor signedInAs(String subject, String... roles) {
        String token = java.util.UUID.randomUUID().toString();
        var jwt = Jwt.withTokenValue(token).header("alg", "RS256").subject(subject);
        if (roles.length > 0) jwt.claim("https://notify.local/roles", java.util.List.of(roles));
        when(jwtDecoder.decode(token)).thenReturn(jwt.build());
        return request -> {
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            return request;
        };
    }

    @BeforeEach
    void emptyClientAccounts() {
        repository.deleteAll();
    }

    private org.springframework.test.web.servlet.ResultActions register(String body) throws Exception {
        return mockMvc.perform(post("/api/clients/register").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    // Scenario 1: Successful registration

    @Test
    void validDetailsCreateAnAccountTheVisitorCanSignInTo() throws Exception {
        when(identityProvider.createUser("alex@example.test", PASSWORD, "Alex", "Tremblay"))
                .thenReturn("auth0|new-client");

        register(VALID_DETAILS)
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.firstName").value("Alex"))
                .andExpect(jsonPath("$.lastName").value("Tremblay"))
                .andExpect(jsonPath("$.phoneNumber").value("+1 514-555-0100"))
                .andExpect(jsonPath("$.password").doesNotExist());

        assertThat(repository.findByAuthSubject("auth0|new-client")).isPresent();

        // The visitor signs in with Auth0 and Notify finds their account.
        mockMvc.perform(get("/api/clients/me").with(signedInAs("auth0|new-client")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Alex"));
    }

    @Test
    void registrationIsOpenToVisitorsWhoAreNotSignedIn() throws Exception {
        when(identityProvider.createUser(any(), any(), any(), any())).thenReturn("auth0|visitor");
        register(VALID_DETAILS).andExpect(status().isCreated());
    }

    @Test
    void phoneNumberIsOptional() throws Exception {
        when(identityProvider.createUser(any(), any(), any(), any())).thenReturn("auth0|no-phone");
        register("""
                {"firstName": "Sam", "lastName": "Roy", "email": "sam@example.test", "password": "%s", "phoneNumber": ""}
                """.formatted(PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phoneNumber").doesNotExist());
    }

    // Scenario 2: Invalid details

    @Test
    void missingDetailsCreateNoAccountAndListTheFieldsToCorrect() throws Exception {
        // Same shape as the register page sends: every field present, blank.
        register("""
                {"firstName": "   ", "lastName": "", "email": "", "password": "", "phoneNumber": ""}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", aMapWithSize(4)))
                .andExpect(jsonPath("$.fieldErrors.firstName").value("Enter your first name."))
                .andExpect(jsonPath("$.fieldErrors.lastName").value("Enter your last name."))
                .andExpect(jsonPath("$.fieldErrors.email").value("Enter your email."))
                .andExpect(jsonPath("$.fieldErrors.password").value("Enter a password."));

        verify(identityProvider, never()).createUser(any(), any(), any(), any());
        assertThat(repository.count()).isZero();
    }

    @Test
    void invalidDetailsCreateNoAccountAndListTheFieldsToCorrect() throws Exception {
        register("""
                {"firstName": "%s", "lastName": "Roy", "email": "not-an-email", "password": "%s", "phoneNumber": "call me"}
                """.formatted("x".repeat(101), java.util.UUID.randomUUID().toString().substring(0, 5)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", aMapWithSize(4)))
                .andExpect(jsonPath("$.fieldErrors.firstName").value("First name must be 100 characters or fewer."))
                .andExpect(jsonPath("$.fieldErrors.email").value("Enter a valid email, like name@example.com."))
                .andExpect(jsonPath("$.fieldErrors.password").exists())
                .andExpect(jsonPath("$.fieldErrors.phoneNumber").value("Enter a valid phone number."));

        verify(identityProvider, never()).createUser(any(), any(), any(), any());
        assertThat(repository.count()).isZero();
    }

    @Test
    void passwordMustMixUppercaseLowercaseAndNumbers() throws Exception {
        register("""
                {"firstName": "Sam", "lastName": "Roy", "email": "sam@example.test", "password": "%s"}
                """.formatted(java.util.UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.password")
                        .value("Use at least 8 characters, with uppercase, lowercase and a number."));
        assertThat(repository.count()).isZero();
    }

    @Test
    void detailsRefusedByAuth0AreShownOnTheirField() throws Exception {
        when(identityProvider.createUser(any(), any(), any(), any()))
                .thenThrow(new SignupRejectedException("email", "We could not create an account with this email."));

        register(VALID_DETAILS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", aMapWithSize(1)))
                .andExpect(jsonPath("$.fieldErrors.email").value("We could not create an account with this email."));
        assertThat(repository.count()).isZero();
    }

    @Test
    void auth0OutageCreatesNoAccount() throws Exception {
        when(identityProvider.createUser(any(), any(), any(), any()))
                .thenThrow(new IdentityProviderUnavailableException("down", null));

        register(VALID_DETAILS)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.title").value("Registration unavailable"));
        assertThat(repository.count()).isZero();
    }

    // Signed-in access

    @Test
    void signedInUserWithoutAnAccountGetsNotFound() throws Exception {
        mockMvc.perform(get("/api/clients/me").with(signedInAs("auth0|not-registered")))
                .andExpect(status().isNotFound());
    }

    @Test
    void accountLookupRequiresSignIn() throws Exception {
        mockMvc.perform(get("/api/clients/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void auth0SignInIsAClient() throws Exception {
        mockMvc.perform(get("/api/me").with(signedInAs("auth0|client")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("auth0|client"))
                .andExpect(jsonPath("$.role").value("CLIENT"));
        // Staff-only endpoints stay closed to clients.
        mockMvc.perform(get("/api/investigations").with(signedInAs("auth0|client")))
                .andExpect(status().isForbidden());
    }

    @Test
    void auth0StaffRoleComesFromTheRolesClaim() throws Exception {
        mockMvc.perform(get("/api/me").with(signedInAs("auth0|manager", "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"));
        // A staff token is not a client.
        mockMvc.perform(get("/api/clients/me").with(signedInAs("auth0|manager", "MANAGER")))
                .andExpect(status().isForbidden());
        // A misspelled role gives no access at all, not client access.
        mockMvc.perform(get("/api/me").with(signedInAs("auth0|typo", "MANGER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/clients/me").with(signedInAs("auth0|typo", "MANGER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void registerPageIsServedByTheFrontend() throws Exception {
        mockMvc.perform(get("/register"))
                .andExpect(status().isOk());
    }
}
