package com.notify.transfer;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import com.notify.investigation.EvidenceCheck;
import com.notify.investigation.EvidenceCheckRepository;
import com.notify.match.CandidateMatch;
import com.notify.match.CandidateMatchRepository;
import com.notify.match.ClientRecord;
import com.notify.match.ClientRecordRepository;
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
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** NTF-38 (US-04.1) acceptance criteria against real NTF-46 cases closed through NTF-40, in PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TransferPackageTests {

    private static final AtomicLong NEXT_CASE_NUMBER = new AtomicLong(6000);
    private static final LocalDate DEATH_DATE = LocalDate.parse("2026-10-21");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static final RequestPostProcessor EMPLOYEE = user("auth0|avery").roles("EMPLOYEE");
    private static final RequestPostProcessor MANAGER = user("auth0|morgan").roles("MANAGER");
    private static final RequestPostProcessor CLIENT = user("Casey Client").roles("CLIENT");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObituaryNoticeRepository notices;
    @Autowired private ClientRecordRepository clients;
    @Autowired private CandidateMatchRepository matches;
    @Autowired private EvidenceCheckRepository evidence;
    @Autowired private TransferPackageRepository packages;

    // Required by the API security configuration (Auth0 tokens); these tests sign in directly.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    /** An NTF-46 case with its client record and notice, and one evidence link. */
    private CandidateMatch openCase() {
        var notice = notices.save(new ObituaryNotice("Jean Tremblay", 1948, DEATH_DATE, "Laval", "La Presse",
                LocalDate.parse("2026-10-23"), "Fictional notice",
                "https://example.com/notice/" + UUID.randomUUID(), Instant.now()));
        var client = clients.save(new ClientRecord(UUID.randomUUID(),
                "L-" + UUID.randomUUID().toString().substring(0, 8), "Jean Tremblay",
                LocalDate.parse("1948-03-12"), "Laval", null, ClientRecord.PolicyStatus.ACTIVE, null));
        var match = matches.save(new CandidateMatch(UUID.randomUUID(), NEXT_CASE_NUMBER.getAndIncrement(),
                notice, client, 94, null, Instant.now()));
        evidence.save(new EvidenceCheck(match.getId(), EvidenceCheck.Kind.LINK,
                "https://example.com/funeral-home/jean-tremblay", "auth0|avery", Instant.now()));
        return match;
    }

    /** NTF-40 Scenario 1, through its API. */
    private CandidateMatch closedAsDeathConfirmed() throws Exception {
        var match = openCase();
        mockMvc.perform(post("/api/investigations/{id}/close", match.getId()).with(EMPLOYEE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"outcome": "DEATH_CONFIRMED", "closingNote": "Obituary and funeral home confirm it."}
                                """))
                .andExpect(status().isOk());
        return match;
    }

    private ResultActions prepare(RequestPostProcessor as, UUID caseId) throws Exception {
        return mockMvc.perform(post("/api/investigations/{id}/transfer", caseId).with(as));
    }

    // Scenario 1: Package is prepared

    @Test
    void preparingAConfirmedDeathCreatesThePackageWithTheClientEvidenceAndNotice() throws Exception {
        var match = closedAsDeathConfirmed();
        var policyNumber = clients.findById(match.getClient().getId()).orElseThrow().getPolicyNumber();

        prepare(EMPLOYEE, match.getId())
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/transfers/")))
                .andExpect(jsonPath("$.caseId").value(match.getId().toString()))
                .andExpect(jsonPath("$.caseNumber").value(match.getCaseNumber()))
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.requestedByName").value("auth0|avery"))
                .andExpect(jsonPath("$.client.policyNumber").value(policyNumber))
                .andExpect(jsonPath("$.client.fullName").value("Jean Tremblay"))
                .andExpect(jsonPath("$.client.birthDate").value("1948-03-12"))
                .andExpect(jsonPath("$.client.dateOfDeath").value("2026-10-21"))
                .andExpect(jsonPath("$.notice.id").value(match.getNotice().getId()))
                .andExpect(jsonPath("$.notice.newspaper").value("La Presse"))
                .andExpect(jsonPath("$.notice.deathDate").value("2026-10-21"))
                .andExpect(jsonPath("$.investigation.closingNote").value("Obituary and funeral home confirm it."))
                .andExpect(jsonPath("$.evidence.length()").value(1))
                .andExpect(jsonPath("$.evidence[0].kind").value("LINK"))
                .andExpect(jsonPath("$.evidence[0].content").value("https://example.com/funeral-home/jean-tremblay"));

        var saved = packages.findFirstByCaseIdOrderByIdDesc(match.getId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(TransferPackage.Status.PENDING_APPROVAL);
        assertThat(saved.getRequestedBy()).isEqualTo("auth0|avery");
        assertThat(saved.getEvidence()).hasSize(1);

        // The case page shows that the package was prepared.
        mockMvc.perform(get("/api/investigations/{id}", match.getId()).with(EMPLOYEE))
                .andExpect(jsonPath("$.transfer.id").value(saved.getId()))
                .andExpect(jsonPath("$.transfer.status").value("PENDING_APPROVAL"));
    }

    @Test
    void thePackageIsSentToTheManagersForReview() throws Exception {
        var match = closedAsDeathConfirmed();
        prepare(EMPLOYEE, match.getId()).andExpect(status().isCreated());
        var id = packages.findFirstByCaseIdOrderByIdDesc(match.getId()).orElseThrow().getId();

        mockMvc.perform(get("/api/transfers").with(MANAGER))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$[*].id", hasItem(id.intValue())));
        mockMvc.perform(get("/api/transfers/{id}", id).with(MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.caseNumber").value(match.getCaseNumber()))
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
    }

    @Test
    void thePackageKeepsTheEvidenceAsItWasWhenPrepared() throws Exception {
        var match = closedAsDeathConfirmed();
        prepare(EMPLOYEE, match.getId()).andExpect(status().isCreated());

        evidence.save(new EvidenceCheck(match.getId(), EvidenceCheck.Kind.NOTE, "Added later", "auth0|avery",
                Instant.now()));

        assertThat(packages.findFirstByCaseIdOrderByIdDesc(match.getId()).orElseThrow().getEvidence())
                .extracting(TransferPackage.Evidence::getContent)
                .containsExactly("https://example.com/funeral-home/jean-tremblay");
    }

    // Scenario 2: Investigation not confirmed

    @Test
    void anOpenInvestigationGetsNoPackageAndAMessage() throws Exception {
        var match = openCase();

        prepare(EMPLOYEE, match.getId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEATH_NOT_CONFIRMED"))
                .andExpect(jsonPath("$.detail").value("The death must be confirmed before a transfer can be "
                        + "prepared. Close the investigation as death confirmed first."));

        assertThat(packages.findFirstByCaseIdOrderByIdDesc(match.getId()).isPresent()).isFalse();
        mockMvc.perform(get("/api/investigations/{id}", match.getId()).with(EMPLOYEE))
                .andExpect(jsonPath("$.transfer").doesNotExist());
    }

    // Other refusals

    @Test
    void aCaseGetsOnlyOnePackage() throws Exception {
        var match = closedAsDeathConfirmed();
        prepare(EMPLOYEE, match.getId()).andExpect(status().isCreated());

        prepare(MANAGER, match.getId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_PREPARED"));
        assertThat(packages.findAll()).filteredOn(transfer -> transfer.getCaseId().equals(match.getId())).hasSize(1);
    }

    @Test
    void anUnknownCaseOrTransferIsNotFound() throws Exception {
        prepare(EMPLOYEE, UUID.randomUUID())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("This investigation does not exist."));
        mockMvc.perform(get("/api/transfers/{id}", Long.MAX_VALUE).with(MANAGER))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyStaffPrepareAndOnlyManagersReview() throws Exception {
        var match = closedAsDeathConfirmed();

        prepare(CLIENT, match.getId()).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/investigations/{id}/transfer", match.getId())).andExpect(status().isUnauthorized());
        assertThat(packages.findFirstByCaseIdOrderByIdDesc(match.getId()).isPresent()).isFalse();

        mockMvc.perform(get("/api/transfers").with(EMPLOYEE)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/transfers").with(CLIENT)).andExpect(status().isForbidden());
    }
}
