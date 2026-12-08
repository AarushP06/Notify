package com.notify.security;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests actual embedded Tomcat cookie serialization, not a MockMvc cookie.
 * The session probe exists only in this test context; it is not a login system.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(HttpsSessionConfigurationTests.SessionProbe.class)
@Testcontainers
class HttpsSessionConfigurationTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Value("${local.server.port}")
    private int port;

    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER).build();

    @Test
    void servletSessionDefaultsProduceSecureHttpOnlyLaxHostOnlyCookie() throws Exception {
        var response = get("/__test/session", false);
        assertThat(response.statusCode()).isEqualTo(200);
        // Do not log cookie values. This validates future servlet sessions, not Auth0 sign-in.
        var cookie = response.headers().firstValue("Set-Cookie").orElseThrow();
        assertThat(cookie.split("=", 2)[0]).isEqualTo("JSESSIONID");
        // Assertion failures must not disclose the session ID either.
        var attributes = cookie.substring(cookie.indexOf(';'));
        assertThat(attributes).contains("; Secure", "; HttpOnly", "; SameSite=Lax", "; Path=/")
                .doesNotContain("Domain=", "Max-Age=", "Expires=");
        assertThat(response.body()).isEqualTo("http:1800");
    }

    @Test
    void directHostDevelopmentDoesNotTrustClientForwardingHeaders() throws Exception {
        var response = get("/__test/session", true);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("http:1800");
        assertThat(response.headers().firstValue("Strict-Transport-Security")).isEmpty();
        assertThat(response.headers().firstValue("X-Content-Type-Options")).contains("nosniff");
        assertThat(response.headers().firstValue("Referrer-Policy"))
                .contains("strict-origin-when-cross-origin");
    }

    @Test
    void anonymousApiDoesNotCreateAnAuthenticationSession() throws Exception {
        var response = get("/api/me", false);
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().allValues("Set-Cookie").isEmpty()).isTrue();
    }

    private HttpResponse<String> get(String path, boolean spoofHeaders) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (spoofHeaders) {
            request.header("Forwarded", "proto=https;host=attacker.invalid")
                    .header("X-Forwarded-Proto", "https")
                    .header("X-Forwarded-Host", "attacker.invalid");
        }
        return client.send(request.GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    @TestComponent
    @RestController
    static class SessionProbe {
        @GetMapping("/__test/session")
        String session(HttpServletRequest request) {
            return request.getScheme() + ":" + request.getSession().getMaxInactiveInterval();
        }
    }
}
