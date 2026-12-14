package com.notify.signin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NTF-57 acceptance criteria for {@code POST /api/auth/sign-in}, with the real security rules.
 * Auth0's token endpoint is replaced by a mock {@link Auth0SignInGateway}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class SignInTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static final String PASSWORD = java.util.UUID.randomUUID() + "Aa1";
    private static final String TOKEN = java.util.UUID.randomUUID().toString();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private Auth0SignInGateway gateway;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private ResultActions signIn(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password)));
    }

    // Scenario 1: Seamless sign-in

    @Test
    void validCredentialsReturnTheAccessTokenWithoutASession() throws Exception {
        when(gateway.signIn("marie.dubois@sunlife.com", PASSWORD))
                .thenReturn(new SignInResponse(TOKEN, 86400L));

        signIn(" marie.dubois@sunlife.com ", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(jsonPath("$.accessToken").value(TOKEN))
                .andExpect(jsonPath("$.expiresIn").value(86400))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    // Scenario 2: Invalid credentials

    @Test
    void wrongCredentialsGiveOneMessageForEmailAndPassword() throws Exception {
        doThrow(new SignInException(SignInException.Reason.WRONG_CREDENTIALS)).when(gateway).signIn(any(), any());

        signIn("marie.dubois@sunlife.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("The email or password is incorrect."))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void otherFailuresHaveNonTechnicalMessages() throws Exception {
        doThrow(new SignInException(SignInException.Reason.TOO_MANY_ATTEMPTS)).when(gateway).signIn(any(), any());
        signIn("a@example.test", PASSWORD).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Too many sign-in attempts. Please wait a few minutes and try again."));

        doThrow(new SignInException(SignInException.Reason.BLOCKED)).when(gateway).signIn(any(), any());
        signIn("a@example.test", PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("This account is blocked. Contact your manager to restore access."));

        doThrow(new SignInException(SignInException.Reason.UNAVAILABLE)).when(gateway).signIn(any(), any());
        signIn("a@example.test", PASSWORD).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("Sign-in is unavailable right now. Please try again in a few minutes."));
    }

    @Test
    void missingDetailsAreRejectedWithoutCallingAuth0() throws Exception {
        signIn("", PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Enter your email and password."));
        signIn("a@example.test", "").andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/auth/sign-in").contentType(MediaType.APPLICATION_JSON).content("not json"))
                .andExpect(status().isBadRequest());
        verify(gateway, never()).signIn(any(), any());
    }

    // Scenario 3: protected endpoints still need a valid token

    @Test
    void protectedEndpointsStillRejectRequestsWithoutAToken() throws Exception {
        mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/sign-in")).andExpect(status().isUnauthorized());
    }

    // Scenario 5: Credentials are protected

    @Test
    void thePasswordIsNeverLoggedOrEchoed(CapturedOutput output) throws Exception {
        doThrow(new SignInException(SignInException.Reason.UNAVAILABLE)).when(gateway).signIn(any(), any());

        String body = signIn("a@example.test", PASSWORD).andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(PASSWORD);
        assertThat(output).doesNotContain(PASSWORD);
        assertThat(new SignInRequest("a@example.test", PASSWORD).toString()).doesNotContain(PASSWORD);
    }
}
