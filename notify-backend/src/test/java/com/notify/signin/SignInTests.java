package com.notify.signin;

import org.junit.jupiter.api.BeforeEach;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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

    @Autowired
    private SignInAttemptLimiter limiter;

    @BeforeEach
    void noRecordedAttempts() {
        limiter.clear();
    }

    private ResultActions signIn(String email, String password) throws Exception {
        return signInFrom("127.0.0.1", email, password);
    }

    private ResultActions signInFrom(String ip, String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password)));
    }

    // Review fix: the public endpoint cannot be used to lock people out.

    @Test
    void wrongPasswordsForOneEmailStopBeforeAuth0WouldBlockTheAccount() throws Exception {
        doThrow(new SignInException(SignInException.Reason.WRONG_CREDENTIALS))
                .when(gateway).signIn(eq("luc.bergeron@sunlife.com"), any(), any());

        // Five wrong passwords, from different machines, reach Auth0 (its own limit is 10).
        for (int i = 1; i <= 5; i++) {
            signInFrom("198.51.100." + i, "luc.bergeron@sunlife.com", PASSWORD).andExpect(status().isUnauthorized());
        }
        // The sixth is refused by Notify without calling Auth0, and says when to try again.
        signInFrom("198.51.100.99", " Luc.Bergeron@SunLife.com ", PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.detail").value("Too many sign-in attempts. Please wait a few minutes and try again."));
        verify(gateway, times(5)).signIn(any(), any(), any());

        // Other people can still sign in.
        when(gateway.signIn(eq("marie.dubois@sunlife.com"), eq(PASSWORD), any()))
                .thenReturn(new SignInResponse(TOKEN, 600L));
        signInFrom("198.51.100.99", "marie.dubois@sunlife.com", PASSWORD).andExpect(status().isOk());
    }

    @Test
    void oneMachineCannotSprayPasswordsAcrossManyEmails() throws Exception {
        doThrow(new SignInException(SignInException.Reason.WRONG_CREDENTIALS)).when(gateway).signIn(any(), any(), any());

        for (int i = 1; i <= 20; i++) {
            signInFrom("203.0.113.9", "person" + i + "@example.test", PASSWORD).andExpect(status().isUnauthorized());
        }
        signInFrom("203.0.113.9", "person21@example.test", PASSWORD).andExpect(status().isTooManyRequests());
        verify(gateway, times(20)).signIn(any(), any(), any());

        // Another machine is not affected.
        signInFrom("203.0.113.10", "person21@example.test", PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void parallelWrongPasswordsCannotGetPastTheLimitWhileAuth0IsAnswering() throws Exception {
        // Auth0 takes a moment to answer, so all requests are in flight at the same time.
        doAnswer(invocation -> {
            Thread.sleep(300);
            throw new SignInException(SignInException.Reason.WRONG_CREDENTIALS);
        }).when(gateway).signIn(any(), any(), any());

        var pool = java.util.concurrent.Executors.newFixedThreadPool(15);
        try {
            var results = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for (int i = 1; i <= 15; i++) {
                String ip = "198.51.100." + i;
                results.add(pool.submit(() -> signInFrom(ip, "luc.bergeron@sunlife.com", PASSWORD)
                        .andReturn().getResponse().getStatus()));
            }
            int tooMany = 0;
            for (var result : results) {
                if (result.get() == 429) tooMany++;
            }
            // Without the person's real IP, at most 5 wrong passwords reach Auth0 (its limit is 10).
            assertThat(tooMany).isEqualTo(10);
        } finally {
            pool.shutdownNow();
        }
        verify(gateway, times(5)).signIn(any(), any(), any());
    }

    @Test
    void withRealIpsAnAttackerCannotLockTheRealPersonOut() throws Exception {
        when(gateway.forwardsClientIp()).thenReturn(true);
        doThrow(new SignInException(SignInException.Reason.WRONG_CREDENTIALS))
                .when(gateway).signIn(eq("luc.bergeron@sunlife.com"), any(), eq("198.51.100.66"));
        when(gateway.signIn(eq("luc.bergeron@sunlife.com"), eq(PASSWORD), eq("192.0.2.10")))
                .thenReturn(new SignInResponse(TOKEN, 600L));

        for (int i = 1; i <= 5; i++) {
            signInFrom("198.51.100.66", "luc.bergeron@sunlife.com", PASSWORD).andExpect(status().isUnauthorized());
        }
        signInFrom("198.51.100.66", "luc.bergeron@sunlife.com", PASSWORD).andExpect(status().isTooManyRequests());

        // The real person, from their own IP address, signs in normally.
        signInFrom("192.0.2.10", "luc.bergeron@sunlife.com", PASSWORD).andExpect(status().isOk());
    }

    @Test
    void anOfficeBehindOneIpCanSignInManyPeople() throws Exception {
        when(gateway.signIn(any(), any(), any())).thenReturn(new SignInResponse(TOKEN, 600L));

        for (int i = 1; i <= 40; i++) {
            signInFrom("203.0.113.50", "employee" + i + "@sunlife.com", PASSWORD).andExpect(status().isOk());
        }
    }

    @Test
    void theRealClientIpIsPassedToTheGateway() throws Exception {
        when(gateway.signIn(any(), any(), any())).thenReturn(new SignInResponse(TOKEN, 600L));

        signInFrom("192.0.2.44", "marie.dubois@sunlife.com", PASSWORD).andExpect(status().isOk());

        verify(gateway).signIn("marie.dubois@sunlife.com", PASSWORD, "192.0.2.44");
    }

    // Scenario 1: Seamless sign-in

    @Test
    void validCredentialsReturnTheAccessTokenWithoutASession() throws Exception {
        when(gateway.signIn(eq("marie.dubois@sunlife.com"), eq(PASSWORD), any()))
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
        doThrow(new SignInException(SignInException.Reason.WRONG_CREDENTIALS)).when(gateway).signIn(any(), any(), any());

        signIn("marie.dubois@sunlife.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("The email or password is incorrect."))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void otherFailuresHaveNonTechnicalMessages() throws Exception {
        doThrow(new SignInException(SignInException.Reason.TOO_MANY_ATTEMPTS)).when(gateway).signIn(any(), any(), any());
        signIn("a@example.test", PASSWORD).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Too many sign-in attempts. Please wait a few minutes and try again."));

        doThrow(new SignInException(SignInException.Reason.BLOCKED)).when(gateway).signIn(any(), any(), any());
        signIn("a@example.test", PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("This account is blocked. Contact your manager to restore access."));

        doThrow(new SignInException(SignInException.Reason.DENIED)).when(gateway).signIn(any(), any(), any());
        signIn("a@example.test", PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("This account can't sign in to Notify right now. Contact your manager."));

        doThrow(new SignInException(SignInException.Reason.MFA_REQUIRED)).when(gateway).signIn(any(), any(), any());
        signIn("a@example.test", PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(
                        "This account needs an extra sign-in step that Notify doesn't support yet. Contact your manager."));

        doThrow(new SignInException(SignInException.Reason.UNAVAILABLE)).when(gateway).signIn(any(), any(), any());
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
        verify(gateway, never()).signIn(any(), any(), any());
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
        doThrow(new SignInException(SignInException.Reason.UNAVAILABLE)).when(gateway).signIn(any(), any(), any());

        String body = signIn("a@example.test", PASSWORD).andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(PASSWORD);
        assertThat(output).doesNotContain(PASSWORD);
        assertThat(new SignInRequest("a@example.test", PASSWORD).toString()).doesNotContain(PASSWORD);
    }
}
