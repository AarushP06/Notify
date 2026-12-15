package com.notify.investigation;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import com.notify.match.CandidateMatch;
import com.notify.match.CandidateMatchRepository;
import com.notify.match.ClientRecord;
import com.notify.match.ClientRecordRepository;
import com.notify.notice.ObituaryNotice;
import com.notify.notice.ObituaryNoticeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The Investigations list ({@code GET /api/investigations}) against real NTF-46 cases in PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class InvestigationListTests {

    private static final AtomicLong NEXT_CASE_NUMBER = new AtomicLong(5000);
    private static final Instant NOW = Instant.parse("2026-12-15T15:00:00Z");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static final RequestPostProcessor EMPLOYEE = user("auth0|avery").roles("EMPLOYEE");

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObituaryNoticeRepository notices;
    @Autowired private ClientRecordRepository clients;
    @Autowired private CandidateMatchRepository matches;
    @Autowired private EvidenceCheckRepository evidence;

    // Required by the API security configuration (Auth0 tokens); these tests sign in directly.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void noCases() {
        jdbc.update("DELETE FROM review_record");
        jdbc.update("DELETE FROM evidence_check");
        jdbc.update("DELETE FROM match_decision");
        jdbc.update("DELETE FROM candidate_match");
        jdbc.update("DELETE FROM client_record");
    }

    private CandidateMatch openCase(String clientName, int score, Instant createdAt) {
        var notice = notices.save(new ObituaryNotice(clientName, 1948, LocalDate.parse("2026-10-21"), "Laval",
                "La Presse", LocalDate.parse("2026-10-23"), "Fictional notice",
                "https://example.com/notice/" + UUID.randomUUID(), Instant.now()));
        long caseNumber = NEXT_CASE_NUMBER.getAndIncrement();
        var client = clients.save(new ClientRecord(UUID.randomUUID(), policyNumberOf(caseNumber), clientName,
                LocalDate.parse("1948-03-12"), "Laval", null, ClientRecord.PolicyStatus.ACTIVE, null));
        return matches.save(new CandidateMatch(UUID.randomUUID(), caseNumber, notice, client, score, null, createdAt));
    }

    // The saved match holds a lazy client that cannot be read outside a transaction, so tests derive the policy number.
    private static String policyNumberOf(long caseNumber) {
        return "L-" + caseNumber;
    }

    private void decide(CandidateMatch match, String decision) throws Exception {
        mockMvc.perform(post("/api/matches/{id}/decision", match.getId()).with(EMPLOYEE)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\": \"" + decision + "\"}"))
                .andExpect(status().isOk());
    }

    // Scenario 1: See existing cases

    @Test
    void listsCasesNewestFirstWithTheirDetails() throws Exception {
        var older = openCase("Jean Tremblay", 94, NOW.minusSeconds(3600));
        var newer = openCase("Chantal Tremblay", 41, NOW);

        for (String role : new String[]{"EMPLOYEE", "MANAGER"}) {
            mockMvc.perform(get("/api/investigations").with(user("staff").roles(role)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].id").value(newer.getId().toString()))
                    .andExpect(jsonPath("$[0].caseNumber").value(newer.getCaseNumber()))
                    .andExpect(jsonPath("$[0].clientName").value("Chantal Tremblay"))
                    .andExpect(jsonPath("$[0].policyNumber").value(policyNumberOf(newer.getCaseNumber())))
                    .andExpect(jsonPath("$[0].score").value(41))
                    .andExpect(jsonPath("$[0].matchStatus").value("PENDING"))
                    .andExpect(jsonPath("$[0].status").value("IN_REVIEW"))
                    .andExpect(jsonPath("$[1].id").value(older.getId().toString()));
        }
    }

    // Scenario 3: Correct statuses

    @Test
    void eachCaseShowsItsMatchDecisionAndInvestigationStatus() throws Exception {
        var pending = openCase("Pending Client", 60, NOW.minusSeconds(30));
        var confirmed = openCase("Confirmed Client", 90, NOW.minusSeconds(20));
        var dismissed = openCase("Dismissed Client", 40, NOW.minusSeconds(10));
        var closed = openCase("Closed Client", 95, NOW);
        decide(confirmed, "SAME_PERSON");
        decide(dismissed, "DIFFERENT_PERSON");
        decide(closed, "SAME_PERSON");
        evidence.save(new EvidenceCheck(closed.getId(), EvidenceCheck.Kind.LINK, "https://example.com/evidence",
                "auth0|avery", NOW));
        mockMvc.perform(post("/api/investigations/{id}/close", closed.getId()).with(EMPLOYEE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\": \"DEATH_CONFIRMED\", \"closingNote\": \"Confirmed.\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/investigations").with(EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(closed.getId().toString()))
                .andExpect(jsonPath("$[0].matchStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$[0].status").value("CLOSED"))
                .andExpect(jsonPath("$[0].outcome").value("DEATH_CONFIRMED"))
                .andExpect(jsonPath("$[1].matchStatus").value("DISMISSED"))
                .andExpect(jsonPath("$[1].status").value("IN_REVIEW"))
                .andExpect(jsonPath("$[2].matchStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$[2].status").value("IN_REVIEW"))
                .andExpect(jsonPath("$[3].id").value(pending.getId().toString()))
                .andExpect(jsonPath("$[3].matchStatus").value("PENDING"))
                .andExpect(jsonPath("$[3].outcome").isEmpty());
    }

    // Scenario 4: Nothing to show

    @Test
    void noCasesGiveAnEmptyList() throws Exception {
        mockMvc.perform(get("/api/investigations").with(EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void clientsAndAnonymousUsersCannotListCases() throws Exception {
        openCase("Jean Tremblay", 94, NOW);
        mockMvc.perform(get("/api/investigations").with(user("client").roles("CLIENT")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/investigations")).andExpect(status().isUnauthorized());
    }
}
