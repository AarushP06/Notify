package com.notify.transfer;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** NTF-24 acceptance criteria against a real PostgreSQL database. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TransferDestinationTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static final RequestPostProcessor MANAGER = user("Morgan Manager").roles("MANAGER");
    private static final RequestPostProcessor EMPLOYEE = user("Avery Employee").roles("EMPLOYEE");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TransferDestinationRepository repository;

    @Autowired
    private TransferDestinationService service;

    // Required by the API security configuration (Auth0 tokens); these tests sign in directly.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void noDestinations() {
        repository.deleteAll();
    }

    private ResultActions save(RequestPostProcessor as, String team, String method, String address) throws Exception {
        return mockMvc.perform(post("/api/transfer-destinations").with(as)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"team": "%s", "method": "%s", "address": "%s"}
                        """.formatted(team, method, address)));
    }

    // Scenario 1: Save a destination

    @Test
    void managerSavesATeamAMethodAndAValidAddress() throws Exception {
        save(MANAGER, "POLICY_ADMINISTRATION", "SECURE_EMAIL", " policy.admin@sunlife.com ")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/transfer-destinations/current"))
                .andExpect(jsonPath("$.teamLabel").value("Policy administration"))
                .andExpect(jsonPath("$.methodLabel").value("Secure email"))
                .andExpect(jsonPath("$.address").value("policy.admin@sunlife.com"))
                .andExpect(jsonPath("$.savedBy").value("Morgan Manager"));

        mockMvc.perform(get("/api/transfer-destinations/current").with(MANAGER))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.team").value("POLICY_ADMINISTRATION"))
                .andExpect(jsonPath("$.method").value("SECURE_EMAIL"))
                .andExpect(jsonPath("$.address").value("policy.admin@sunlife.com"));
    }

    @Test
    void transfersApprovedAfterASaveAreSentToTheNewDestination() throws Exception {
        save(MANAGER, "POLICY_ADMINISTRATION", "SECURE_EMAIL", "policy.admin@sunlife.com").andExpect(status().isCreated());
        Instant approvedBeforeChange = Instant.now();
        Thread.sleep(5);
        save(MANAGER, "CLAIMS", "SFTP", "sftp://files.sunlife.com/claims").andExpect(status().isCreated());
        Instant approvedAfterChange = Instant.now();

        assertThat(service.destinationForTransferApprovedAt(approvedAfterChange))
                .hasValueSatisfying(destination -> {
                    assertThat(destination.getTeam()).isEqualTo(TransferTeam.CLAIMS);
                    assertThat(destination.getAddress()).isEqualTo("sftp://files.sunlife.com/claims");
                });
        assertThat(service.destinationForTransferApprovedAt(approvedBeforeChange))
                .hasValueSatisfying(destination -> assertThat(destination.getTeam()).isEqualTo(TransferTeam.POLICY_ADMINISTRATION));
        // Earlier destinations are kept for audit.
        assertThat(repository.count()).isEqualTo(2);
    }

    @Test
    void noDestinationYetIsNotFound() throws Exception {
        mockMvc.perform(get("/api/transfer-destinations/current").with(MANAGER)).andExpect(status().isNotFound());
        assertThat(service.destinationForTransferApprovedAt(Instant.now())).isEmpty();
    }

    // Scenario 2: Invalid address

    @Test
    void emailWithoutAFullAddressIsNotSavedAndTheFormatIsExplained() throws Exception {
        for (String address : new String[]{"policy.admin@sunlife", "policy.admin", "@sunlife.com", "a b@sunlife.com",
                "sftp://files.sunlife.com"}) {
            save(MANAGER, "POLICY_ADMINISTRATION", "SECURE_EMAIL", address)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.address")
                            .value("Enter a full email address, for example name@sunlife.com."));
        }
        assertThat(repository.count()).isZero();
    }

    @Test
    void sftpAddressMustBeAnSftpLocation() throws Exception {
        save(MANAGER, "CLAIMS", "SFTP", "claims@sunlife.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.address")
                        .value("Enter a full SFTP address, for example sftp://files.sunlife.com/transfers."));
        assertThat(repository.count()).isZero();
    }

    @Test
    void missingDetailsAreListedAndNothingIsSaved() throws Exception {
        mockMvc.perform(post("/api/transfer-destinations").with(MANAGER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"address\": \"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.team").value("Choose a destination team."))
                .andExpect(jsonPath("$.fieldErrors.method").value("Choose a delivery method."))
                .andExpect(jsonPath("$.fieldErrors.address").value("Enter a delivery address."));
        save(MANAGER, "MARKETING", "FAX", "x@sunlife.com").andExpect(status().isBadRequest());
        assertThat(repository.count()).isZero();
    }

    // Only a manager can change it

    @Test
    void onlyAManagerCanSeeOrChangeTheDestination() throws Exception {
        save(EMPLOYEE, "CLAIMS", "SECURE_EMAIL", "claims@sunlife.com").andExpect(status().isForbidden());
        mockMvc.perform(get("/api/transfer-destinations/current").with(EMPLOYEE)).andExpect(status().isForbidden());
        save(user("Casey Client").roles("CLIENT"), "CLAIMS", "SECURE_EMAIL", "claims@sunlife.com")
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/transfer-destinations").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        assertThat(repository.count()).isZero();
    }
}
