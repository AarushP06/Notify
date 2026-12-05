package com.notify.security;

import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

// @TestComponent keeps full-app tests (@SpringBootTest) from scanning this probe: only tests
// that @Import it get it, so its stand-in endpoints never clash with real ones like /api/clients/register.
@TestComponent
@RestController
class SecurityProbeController {

    @GetMapping({"/api/accounts", "/api/accounts/1", "/api/transfers", "/api/investigations",
            "/api/statistics/workload", "/api/statistics/overview", "/api/support-tickets",
            "/api/public/obituaries"})
    String getProbe() {
        return "allowed";
    }

    @PostMapping({"/api/accounts", "/api/support-tickets", "/api/support-tickets/1/replies",
            "/api/clients/register"})
    String postProbe() {
        return "allowed";
    }
}
