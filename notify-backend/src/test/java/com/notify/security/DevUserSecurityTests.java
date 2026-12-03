package com.notify.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MeController.class)
@ActiveProfiles("dev")
@TestPropertySource(properties = {
        "notify.dev-user.name=Morgan Manager",
        "notify.dev-user.role=MANAGER"
})
@Import({SecurityConfiguration.class, DevUser.class, SecurityConfigurationTests.ProbeController.class})
class DevUserSecurityTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void configuredDevManagerCanAccessManagerEndpoint() throws Exception {
        mockMvc.perform(get("/api/manager/probe"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"name\":\"Morgan Manager\",\"role\":\"MANAGER\"}"));
    }
}
