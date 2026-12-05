package com.notify.security;

import com.notify.infrastructure.SpaFallbackController;
import com.notify.infrastructure.StatusController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({MeController.class, StatusController.class, SpaFallbackController.class})
@Import({SecurityConfiguration.class, SecurityProbeController.class})
class SecurityConfigurationTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JdbcTemplate jdbcTemplate;

    @Test
    void employeeCannotAccessManagerEndpoints() throws Exception {
        for (String path : new String[]{"/api/accounts", "/api/accounts/1", "/api/transfers",
                "/api/statistics/workload"}) {
            mockMvc.perform(get(path).with(user("Avery Employee").roles("EMPLOYEE")))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void managerCanAccessManagerEndpoints() throws Exception {
        for (String path : new String[]{"/api/accounts", "/api/accounts/1", "/api/transfers",
                "/api/support-tickets"}) {
            mockMvc.perform(get(path).with(user("Morgan Manager").roles("MANAGER")))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void clientCannotAccessStaffOrManagerEndpoints() throws Exception {
        for (String path : new String[]{"/api/investigations", "/api/accounts", "/api/accounts/1"}) {
            mockMvc.perform(get(path).with(user("Casey Client").roles("CLIENT")))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void supportTicketMethodsRequireTheirAssignedRoles() throws Exception {
        mockMvc.perform(get("/api/support-tickets").with(user("Casey Client").roles("CLIENT")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/support-tickets").with(user("Avery Employee").roles("EMPLOYEE")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/support-tickets/1/replies").with(user("Casey Client").roles("CLIENT")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/support-tickets/1/replies").with(user("Morgan Manager").roles("MANAGER")))
                .andExpect(status().isOk());
    }

    @Test
    void clientCanAccessMeAndSubmitSupportTicket() throws Exception {
        mockMvc.perform(get("/api/me").with(user("Casey Client").roles("CLIENT")))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"name\":\"Casey Client\",\"role\":\"CLIENT\"}"));
        mockMvc.perform(post("/api/support-tickets").with(user("Casey Client").roles("CLIENT")))
                .andExpect(status().isOk());
    }

    @Test
    void employeeCanAccessGeneralStatistics() throws Exception {
        mockMvc.perform(get("/api/statistics/overview").with(user("Avery Employee").roles("EMPLOYEE")))
                .andExpect(status().isOk());
    }

    @Test
    void managerCanPostWithoutCsrfToken() throws Exception {
        mockMvc.perform(post("/api/accounts").with(user("Morgan Manager").roles("MANAGER")))
                .andExpect(status().isOk());
    }

    @Test
    void unsupportedRoleGetsForbidden() throws Exception {
        mockMvc.perform(get("/api/me").with(user("Other User").roles("OTHER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void meReturnsCurrentUsersNameAndRole() throws Exception {
        mockMvc.perform(get("/api/me").with(user("Avery Employee").roles("EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"name\":\"Avery Employee\",\"role\":\"EMPLOYEE\"}"));
    }

    @Test
    void apiRequiresAuthenticationWithoutDevProfile() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void statusRemainsPublic() throws Exception {
        when(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).thenReturn(1);
        mockMvc.perform(get("/api/status"))
                .andExpect(status().isOk());
    }

    @Test
    void publicObituariesAndClientRegistrationRemainPublic() throws Exception {
        mockMvc.perform(get("/api/public/obituaries"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/clients/register"))
                .andExpect(status().isOk());
    }

    @Test
    void homePageRemainsPublic() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"));
        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk());
    }

    @Test
    void assetsAndClientRoutesRemainPublic() throws Exception {
        mockMvc.perform(get("/assets/probe.js"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/example/client/route"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));
    }
}
