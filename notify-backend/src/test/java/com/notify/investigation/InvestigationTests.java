package com.notify.investigation;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import com.notify.match.CandidateMatch;
import com.notify.match.CandidateMatchRepository;
import com.notify.match.ClientRecord;
import com.notify.match.ClientRecordRepository;
import com.notify.account.UserAccount;
import com.notify.account.UserAccountRepository;
import com.notify.security.Role;
import com.notify.notice.ObituaryNotice;
import com.notify.notice.ObituaryNoticeRepository;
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

/** NTF-40 (US-03.3) acceptance criteria against real NTF-46 cases in PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class InvestigationTests {

    private static final AtomicLong NEXT_CASE_NUMBER = new AtomicLong(4000);
    private static final LocalDate DEATH_DATE = LocalDate.parse("2026-10-21");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static final RequestPostProcessor EMPLOYEE = user("auth0|avery").roles("EMPLOYEE");
    private static final RequestPostProcessor CLIENT = user("Casey Client").roles("CLIENT");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObituaryNoticeRepository notices;
    @Autowired private ClientRecordRepository clients;
    @Autowired private CandidateMatchRepository matches;
    @Autowired private ReviewRecordRepository reviews;
    @Autowired private EvidenceCheckRepository evidence;
    @Autowired private UserAccountRepository accounts;

    // Required by the API security configuration (Auth0 tokens); these tests sign in directly.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    /** An NTF-46 case with its client record and notice, plus evidence (NTF-47 is not merged yet). */
    private CandidateMatch openCase(int evidenceItems) {
        var notice = notices.save(new ObituaryNotice("Jean Tremblay", 1948, DEATH_DATE, "Laval", "La Presse",
                LocalDate.parse("2026-10-23"), "Fictional notice",
                "https://example.com/notice/" + UUID.randomUUID(), Instant.now()));
        var client = clients.save(new ClientRecord(UUID.randomUUID(),
                "L-" + UUID.randomUUID().toString().substring(0, 8), "Jean Tremblay",
                LocalDate.parse("1948-03-12"), "Laval", null, ClientRecord.PolicyStatus.ACTIVE, null));
        var match = matches.save(new CandidateMatch(UUID.randomUUID(), NEXT_CASE_NUMBER.getAndIncrement(),
                notice, client, 94, null, Instant.now()));
        for (int i = 0; i < evidenceItems; i++) {
            evidence.save(new EvidenceCheck(match.getId(), EvidenceCheck.Kind.LINK,
                    "https://example.com/evidence/" + i, "auth0|avery", Instant.now()));
        }
        return match;
    }

    private ResultActions close(RequestPostProcessor as, UUID id, String body) throws Exception {
        return mockMvc.perform(post("/api/investigations/{id}/close", id).with(as)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions closeAsDeathConfirmed(UUID id) throws Exception {
        return close(EMPLOYEE, id, """
                {"outcome": "DEATH_CONFIRMED", "closingNote": "  Obituary and funeral home confirm it.  "}
                """);
    }

    private LocalDate dateOfDeath(CandidateMatch match) {
        return clients.findById(match.getClient().getId()).orElseThrow().getDateOfDeath();
    }

    // Scenario 1: Confirm a death

    @Test
    void closingWithEvidenceClosesTheCaseAndMarksTheClientDeceased() throws Exception {
        var match = openCase(1);

        closeAsDeathConfirmed(match.getId())
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.caseNumber").value(match.getCaseNumber()))
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.outcome").value("DEATH_CONFIRMED"))
                .andExpect(jsonPath("$.closingNote").value("Obituary and funeral home confirm it."))
                .andExpect(jsonPath("$.closedBy").value("auth0|avery"))
                .andExpect(jsonPath("$.client.confirmedDeceased").value(true))
                .andExpect(jsonPath("$.client.dateOfDeath").value("2026-10-21"));

        var saved = reviews.findById(match.getId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(ReviewStatus.CLOSED);
        assertThat(saved.getOutcome()).isEqualTo(Outcome.DEATH_CONFIRMED);
        assertThat(dateOfDeath(match)).isEqualTo(DEATH_DATE);

        mockMvc.perform(get("/api/investigations/{id}", match.getId()).with(EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.evidenceCount").value(1))
                .andExpect(jsonPath("$.client.confirmedDeceased").value(true));
    }

    // Scenario 2: No evidence

    @Test
    void closingWithoutEvidenceKeepsTheCaseOpenAndAsksForEvidence() throws Exception {
        var match = openCase(0);

        closeAsDeathConfirmed(match.getId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVIDENCE_REQUIRED"))
                .andExpect(jsonPath("$.detail")
                        .value("Add evidence to this investigation before closing it as death confirmed."));

        assertThat(reviews.existsById(match.getId())).isFalse();
        assertThat(dateOfDeath(match)).isNull();
        mockMvc.perform(get("/api/investigations/{id}", match.getId()).with(EMPLOYEE))
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.client.confirmedDeceased").value(false));
    }

    // NTF-46 decisions, UC-10 exceptions and validation

    @Test
    void aMatchDismissedAsADifferentPersonCannotConfirmTheDeath() throws Exception {
        var match = openCase(1);
        mockMvc.perform(post("/api/matches/{id}/decision", match.getId()).with(EMPLOYEE)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\": \"DIFFERENT_PERSON\"}"))
                .andExpect(status().isOk());

        closeAsDeathConfirmed(match.getId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MATCH_DISMISSED"));
        assertThat(dateOfDeath(match)).isNull();
    }

    @Test
    void anAlreadyClosedCaseCannotBeClosedAgain() throws Exception {
        var match = openCase(1);
        closeAsDeathConfirmed(match.getId()).andExpect(status().isOk());

        closeAsDeathConfirmed(match.getId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_CLOSED"));
    }

    @Test
    void anOutcomeAndAClosingNoteAreRequired() throws Exception {
        var match = openCase(1);

        close(EMPLOYEE, match.getId(), """
                {"outcome": "DEATH_CONFIRMED", "closingNote": "   "}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.closingNote").value("Write a closing note."));
        close(EMPLOYEE, match.getId(), """
                {"closingNote": "Confirmed."}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.outcome").value("Choose an outcome."));

        assertThat(reviews.existsById(match.getId())).isFalse();
    }

    @Test
    void closingAsClientAliveIsNotAvailableYet() throws Exception {
        var match = openCase(1);

        close(EMPLOYEE, match.getId(), """
                {"outcome": "CLIENT_ALIVE", "closingNote": "Spoke with the client."}
                """)
                .andExpect(status().isBadRequest());

        assertThat(reviews.existsById(match.getId())).isFalse();
    }

    @Test
    void anUnknownCaseIsNotFound() throws Exception {
        closeAsDeathConfirmed(UUID.randomUUID()).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/investigations/{id}", UUID.randomUUID()).with(EMPLOYEE))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/investigations/not-a-uuid").with(EMPLOYEE)).andExpect(status().isNotFound());
    }

    @Test
    void clientsAndAnonymousUsersCannotCloseCases() throws Exception {
        var match = openCase(1);

        close(CLIENT, match.getId(), """
                {"outcome": "DEATH_CONFIRMED", "closingNote": "Confirmed."}
                """)
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/investigations/{id}/close", match.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\": \"DEATH_CONFIRMED\", \"closingNote\": \"x\"}"))
                .andExpect(status().isUnauthorized());
        assertThat(reviews.existsById(match.getId())).isFalse();
    }

    private ResultActions addEvidence(UUID id, String body) throws Exception {
        return mockMvc.perform(post("/api/investigations/{id}/evidence", id).with(EMPLOYEE)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void noteKeepsTypedTextAndAuthorAndAppearsInHistoryAndCanCloseCase() throws Exception {
        var match = openCase(0);
        var before = Instant.now();
        addEvidence(match.getId(), "{\"kind\":\"NOTE\",\"content\":\"First line\\nSecond line\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("NOTE"))
                .andExpect(jsonPath("$.addedBy").value("auth0|avery"))
                .andExpect(jsonPath("$.addedByName").value("auth0|avery"));
        var saved = evidence.findByCaseIdOrderByAddedAtDescIdDesc(match.getId()).getFirst();
        assertThat(saved.getContent()).isEqualTo("First line\nSecond line");
        assertThat(saved.getAddedAt()).isBetween(before, Instant.now());
        mockMvc.perform(get("/api/investigations/{id}/history", match.getId()).with(EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Note added"))
                .andExpect(jsonPath("$[0].details").value("First line\nSecond line"))
                .andExpect(jsonPath("$[1].title").value("Match found by system"));
        closeAsDeathConfirmed(match.getId()).andExpect(status().isOk());
        mockMvc.perform(get("/api/investigations/{id}/history", match.getId()).with(EMPLOYEE))
                .andExpect(jsonPath("$[0].title").value("Case closed: death confirmed"));
    }

    @Test
    void linkAppearsInEvidenceAndHistory() throws Exception {
        var match = openCase(0);
        addEvidence(match.getId(), "{\"kind\":\"LINK\",\"content\":\"/notices/" + match.getNotice().getId() + "\"}")
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/investigations/{id}/evidence", match.getId()).with(EMPLOYEE))
                .andExpect(jsonPath("$[0].content").value("/notices/" + match.getNotice().getId()));
        mockMvc.perform(get("/api/investigations/{id}/history", match.getId()).with(EMPLOYEE))
                .andExpect(jsonPath("$[0].title").value("Evidence added"));
    }

    @Test
    void invalidEvidenceIsRejected() throws Exception {
        var match = openCase(0);
        for (String body : new String[] {
                "{\"kind\":\"NOTE\",\"content\":\"   \"}",
                "{\"kind\":\"NOTE\",\"content\":\"" + "x".repeat(2001) + "\"}",
                "{\"kind\":\"LINK\",\"content\":\"javascript:alert(1)\"}",
                "{\"kind\":\"LINK\",\"content\":\"http://example.com\"}",
                "{\"kind\":\"LINK\",\"content\":\"data:text/plain,bad\"}",
                "{\"kind\":\"DOCUMENT\",\"content\":\"file\"}"
        }) addEvidence(match.getId(), body).andExpect(status().isBadRequest());
        assertThat(evidence.countByCaseId(match.getId())).isZero();
    }

    @Test
    void closedAndUnknownCasesAndUnauthorizedCallersAreRejected() throws Exception {
        var match = openCase(1);
        closeAsDeathConfirmed(match.getId()).andExpect(status().isOk());
        addEvidence(match.getId(), "{\"kind\":\"NOTE\",\"content\":\"too late\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CASE_CLOSED"));
        addEvidence(UUID.randomUUID(), "{\"kind\":\"NOTE\",\"content\":\"missing\"}")
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/investigations/{id}/evidence", UUID.randomUUID()).with(EMPLOYEE))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/investigations/{id}/history", UUID.randomUUID()).with(EMPLOYEE))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/investigations/{id}/history", match.getId()).with(CLIENT))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/investigations/{id}/evidence", match.getId()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/investigations/{id}/evidence", match.getId()).with(CLIENT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"NOTE\",\"content\":\"blocked\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/investigations/{id}/evidence", match.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"NOTE\",\"content\":\"blocked\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void managerNameAndDecisionsAreMergedIntoNewestFirstHistory() throws Exception {
        var match = openCase(0);
        var subject = "auth0|manager-" + UUID.randomUUID();
        accounts.save(new UserAccount(UUID.randomUUID(), subject, "Morgan Manager",
                "morgan-" + UUID.randomUUID() + "@example.com", Role.MANAGER,
                UserAccount.Language.EN, Set.of(), Instant.now()));
        var manager = user(subject).roles("MANAGER");
        mockMvc.perform(post("/api/matches/{id}/decision", match.getId()).with(manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"NOT_SURE\",\"reason\":\"Need a call\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/investigations/{id}/evidence", match.getId()).with(manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"NOTE\",\"content\":\"Called the family\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.addedBy").value(subject))
                .andExpect(jsonPath("$.addedByName").value("Morgan Manager"));
        mockMvc.perform(get("/api/investigations/{id}/evidence", match.getId()).with(manager))
                .andExpect(jsonPath("$[0].addedByName").value("Morgan Manager"));
        mockMvc.perform(get("/api/investigations/{id}/history", match.getId()).with(manager))
                .andExpect(jsonPath("$[0].title").value("Note added"))
                .andExpect(jsonPath("$[1].title").value("Marked as not sure"))
                .andExpect(jsonPath("$[1].details").value("Need a call"))
                .andExpect(jsonPath("$[1].authorName").value("Morgan Manager"))
                .andExpect(jsonPath("$[2].title").value("Match found by system"));
    }
}
