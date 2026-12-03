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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({MeController.class, StatusController.class, SpaFallbackController.class})
@Import({SecurityConfiguration.class, SecurityConfigurationTests.ProbeController.class})
class SecurityConfigurationTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JdbcTemplate jdbcTemplate;

    @Test
    void employeeCannotAccessManagerEndpoint() throws Exception {
        mockMvc.perform(get("/api/manager/probe").with(user("Avery Employee").roles("EMPLOYEE")))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerCanAccessManagerEndpoint() throws Exception {
        mockMvc.perform(get("/api/manager/probe").with(user("Morgan Manager").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(content().string("manager allowed"));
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
    void homePageRemainsPublic() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk());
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

    @RestController
    static class ProbeController {
        @GetMapping("/api/manager/probe")
        String manager() {
            return "manager allowed";
        }
    }
}
