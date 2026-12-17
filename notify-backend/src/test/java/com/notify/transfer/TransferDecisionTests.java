package com.notify.transfer;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import tools.jackson.databind.ObjectMapper;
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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NTF-33 (US-04.2) acceptance criteria: a manager approves or rejects an NTF-38 transfer package, on real
 * NTF-46 cases closed through NTF-40, in PostgreSQL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TransferDecisionTests {

    private static final AtomicLong NEXT_CASE_NUMBER = new AtomicLong(7000);
    private static final LocalDate DEATH_DATE = LocalDate.parse("2026-10-21");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    /** Each test has its own employee, so notifications from other tests never show up. */
    private final String employeeSubject = "auth0|employee-" + UUID.randomUUID();
    private final RequestPostProcessor employee = user(employeeSubject).roles("EMPLOYEE");
    private static final RequestPostProcessor MANAGER = user("auth0|morgan").roles("MANAGER");
    private static final RequestPostProcessor CLIENT = user("Casey Client").roles("CLIENT");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper json;
    @Autowired private ObituaryNoticeRepository notices;
    @Autowired private ClientRecordRepository clients;
    @Autowired private CandidateMatchRepository matches;
    @Autowired private EvidenceCheckRepository evidence;
    @Autowired private TransferPackageRepository packages;

    // Required by the API security configuration (Auth0 tokens); these tests sign in directly.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    /** An NTF-46 case closed as death confirmed (NTF-40), with a package waiting for review (NTF-38). */
    private CandidateMatch pendingTransfer() throws Exception {
        return pendingTransfer(employee, "Jean Tremblay");
    }

    private CandidateMatch pendingTransfer(RequestPostProcessor preparedBy, String clientName) throws Exception {
        var notice = notices.save(new ObituaryNotice("Jean Tremblay", 1948, DEATH_DATE, "Laval", "La Presse",
                LocalDate.parse("2026-10-23"), "Fictional notice",
                "https://example.com/notice/" + UUID.randomUUID(), Instant.now()));
        var client = clients.save(new ClientRecord(UUID.randomUUID(),
                "L-" + UUID.randomUUID().toString().substring(0, 8), clientName,
                LocalDate.parse("1948-03-12"), "Laval", null, ClientRecord.PolicyStatus.ACTIVE, null));
        var match = matches.save(new CandidateMatch(UUID.randomUUID(), NEXT_CASE_NUMBER.getAndIncrement(),
                notice, client, 94, null, Instant.now()));
        evidence.save(new EvidenceCheck(match.getId(), EvidenceCheck.Kind.LINK,
                "https://example.com/funeral-home/jean-tremblay", employeeSubject, Instant.now()));
        closeAsDeathConfirmed(match.getId());
        mockMvc.perform(post("/api/investigations/{id}/transfer", match.getId()).with(preparedBy))
                .andExpect(status().isCreated());
        return match;
    }

    private void closeAsDeathConfirmed(UUID caseId) throws Exception {
        mockMvc.perform(post("/api/investigations/{id}/close", caseId).with(employee)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"outcome": "DEATH_CONFIRMED", "closingNote": "Obituary and funeral home confirm it."}
                                """))
                .andExpect(status().isOk());
    }

    private long transferOf(CandidateMatch match) {
        return packages.findFirstByCaseIdOrderByIdDesc(match.getId()).orElseThrow().getId();
    }

    private ResultActions approve(RequestPostProcessor as, long transferId) throws Exception {
        return mockMvc.perform(post("/api/transfers/{id}/approve", transferId).with(as));
    }

    private ResultActions reject(RequestPostProcessor as, long transferId, String reason) throws Exception {
        return mockMvc.perform(post("/api/transfers/{id}/reject", transferId).with(as)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("reason", reason))));
    }

    // Scenario 1: Approve a transfer

    @Test
    void approvingMarksTheTransferApprovedAndNotifiesTheEmployeeWhoPreparedIt() throws Exception {
        var match = pendingTransfer();
        var id = transferOf(match);

        approve(MANAGER, id)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decision.decidedByName").value("auth0|morgan"))
                .andExpect(jsonPath("$.decision.decidedAt").isNotEmpty())
                .andExpect(jsonPath("$.decision.reason").doesNotExist());

        var saved = packages.findById(id).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(TransferPackage.Status.APPROVED);
        assertThat(saved.getDecidedBy()).isEqualTo("auth0|morgan");

        mockMvc.perform(get("/api/notifications").with(employee))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].kind").value("TRANSFER_APPROVED"))
                .andExpect(jsonPath("$[0].message").value(
                        "Your transfer for case #%d (Jean Tremblay) was approved by a manager."
                                .formatted(match.getCaseNumber())))
                .andExpect(jsonPath("$[0].link").value("/investigations/" + match.getId()))
                .andExpect(jsonPath("$[0].read").value(false));

        // The investigation stays closed, and its history shows the approval.
        mockMvc.perform(get("/api/investigations/{id}", match.getId()).with(employee))
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.transfer.status").value("APPROVED"));
        mockMvc.perform(get("/api/investigations/{id}/history", match.getId()).with(employee))
                .andExpect(jsonPath("$[*].type", hasItem("TRANSFER_APPROVED")))
                .andExpect(jsonPath("$[*].type", hasItem("TRANSFER_PREPARED")));
    }

    @Test
    void anApprovedTransferStaysTheCasesOnlyPackage() throws Exception {
        var match = pendingTransfer();
        approve(MANAGER, transferOf(match)).andExpect(status().isOk());

        mockMvc.perform(post("/api/investigations/{id}/transfer", match.getId()).with(employee))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_PREPARED"));
    }

    @Test
    void aManagerCannotApproveATransferTheyPreparedThemselves() throws Exception {
        var match = pendingTransfer(MANAGER, "Jean Tremblay");
        var id = transferOf(match);

        approve(MANAGER, id)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWN_TRANSFER"))
                .andExpect(jsonPath("$.detail").value("Another manager must review this transfer."));
        assertThat(packages.findById(id).orElseThrow().getStatus()).isEqualTo(TransferPackage.Status.PENDING_APPROVAL);

        // Another manager reviews it.
        approve(user("auth0|riley").roles("MANAGER"), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    // Scenario 2: Reject a transfer

    @Test
    void theLongestRejectionStillFitsInTheNotification() throws Exception {
        // Longest client name (200) and reason (1,000): the message must still be saved.
        var match = pendingTransfer(employee, "J".repeat(200));
        var reason = "x".repeat(TransferPackageService.MAX_REASON_LENGTH);

        reject(MANAGER, transferOf(match), reason).andExpect(status().isOk());
        mockMvc.perform(get("/api/notifications").with(employee))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].kind").value("TRANSFER_REJECTED"));
    }

    @Test
    void rejectingWithAReasonReopensTheInvestigationWithTheReasonAttached() throws Exception {
        var match = pendingTransfer();
        var id = transferOf(match);
        var reason = "The birth year in the notice does not match the policy.";

        reject(MANAGER, id, "  " + reason + "  ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decision.reason").value(reason))
                // The package keeps what was reviewed, including the closing note.
                .andExpect(jsonPath("$.investigation.closingNote").value("Obituary and funeral home confirm it."));

        // The investigation is open again, with the reason on the case page and in its history.
        mockMvc.perform(get("/api/investigations/{id}", match.getId()).with(employee))
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.outcome").doesNotExist())
                .andExpect(jsonPath("$.closingNote").doesNotExist())
                .andExpect(jsonPath("$.client.confirmedDeceased").value(false))
                .andExpect(jsonPath("$.transfer.status").value("REJECTED"))
                .andExpect(jsonPath("$.transfer.decisionReason").value(reason))
                .andExpect(jsonPath("$.transfer.decidedByName").value("auth0|morgan"));
        mockMvc.perform(get("/api/investigations/{id}/history", match.getId()).with(employee))
                .andExpect(jsonPath("$[0].type").value("TRANSFER_REJECTED"))
                .andExpect(jsonPath("$[0].title").value("Transfer rejected: investigation reopened"))
                .andExpect(jsonPath("$[0].details").value(reason))
                // The closing the rejection undid is still in the history.
                .andExpect(jsonPath("$[*].type", hasItem("CASE_CLOSED")));
        assertThat(clients.findById(match.getClient().getId()).orElseThrow().getDateOfDeath()).isNull();

        mockMvc.perform(get("/api/notifications").with(employee))
                .andExpect(jsonPath("$[0].kind").value("TRANSFER_REJECTED"))
                .andExpect(jsonPath("$[0].message").value(containsString(reason)))
                .andExpect(jsonPath("$[0].message").value(containsString("policy. The investigation is open again.")));
    }

    @Test
    void theReasonEndsTheSentenceWithOnePeriod() {
        assertThat(TransferPackageService.sentence("Wrong person")).isEqualTo("Wrong person.");
        assertThat(TransferPackageService.sentence("Wrong person.")).isEqualTo("Wrong person.");
        assertThat(TransferPackageService.sentence("Wrong person?")).isEqualTo("Wrong person?");
    }

    @Test
    void afterARejectionTheEmployeeCanAddEvidenceCloseAgainAndPrepareANewPackage() throws Exception {
        var match = pendingTransfer();
        var rejected = transferOf(match);
        reject(MANAGER, rejected, "Add the funeral home's confirmation.").andExpect(status().isOk());

        mockMvc.perform(post("/api/investigations/{id}/evidence", match.getId()).with(employee)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"kind": "NOTE", "content": "Funeral home confirmed by phone."}
                                """))
                .andExpect(status().isOk());
        closeAsDeathConfirmed(match.getId());
        mockMvc.perform(post("/api/investigations/{id}/transfer", match.getId()).with(employee))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.evidence.length()").value(2));

        assertThat(transferOf(match)).isNotEqualTo(rejected);
        assertThat(packages.findById(rejected).orElseThrow().getStatus()).isEqualTo(TransferPackage.Status.REJECTED);
        mockMvc.perform(get("/api/investigations/{id}", match.getId()).with(employee))
                .andExpect(jsonPath("$.transfer.status").value("PENDING_APPROVAL"));
    }

    @Test
    void aRejectionNeedsAReasonAndChangesNothingWithoutOne() throws Exception {
        var match = pendingTransfer();
        var id = transferOf(match);

        for (String reason : new String[] {"", "   "}) {
            reject(MANAGER, id, reason)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.reason").value("Give a reason for rejecting this transfer."));
        }
        mockMvc.perform(post("/api/transfers/{id}/reject", id).with(MANAGER)).andExpect(status().isBadRequest());
        reject(MANAGER, id, "x".repeat(TransferPackageService.MAX_REASON_LENGTH + 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.reason").value("The reason must be at most 1000 characters."));

        assertThat(packages.findById(id).orElseThrow().getStatus()).isEqualTo(TransferPackage.Status.PENDING_APPROVAL);
        mockMvc.perform(get("/api/investigations/{id}", match.getId()).with(employee))
                .andExpect(jsonPath("$.status").value("CLOSED"));
        mockMvc.perform(get("/api/notifications").with(employee)).andExpect(jsonPath("$.length()").value(0));
    }

    // Scenario 3: Employee access

    @Test
    void anEmployeeCannotApproveOrRejectATransfer() throws Exception {
        var match = pendingTransfer();
        var id = transferOf(match);

        approve(employee, id).andExpect(status().isForbidden());
        reject(employee, id, "I changed my mind.").andExpect(status().isForbidden());
        approve(CLIENT, id).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/transfers/{id}/approve", id)).andExpect(status().isUnauthorized());

        assertThat(packages.findById(id).orElseThrow().getStatus()).isEqualTo(TransferPackage.Status.PENDING_APPROVAL);
    }

    // A transfer is decided once

    @Test
    void aDecidedTransferCannotBeDecidedAgain() throws Exception {
        var match = pendingTransfer();
        var id = transferOf(match);
        approve(MANAGER, id).andExpect(status().isOk());

        approve(MANAGER, id)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_DECIDED"))
                .andExpect(jsonPath("$.detail").value("This transfer was already approved."));
        reject(MANAGER, id, "Too late.")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This transfer was already approved."));

        assertThat(packages.findById(id).orElseThrow().getStatus()).isEqualTo(TransferPackage.Status.APPROVED);
        mockMvc.perform(get("/api/notifications").with(employee)).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void anUnknownTransferIsNotFound() throws Exception {
        approve(MANAGER, Long.MAX_VALUE).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("This transfer does not exist."));
        reject(MANAGER, Long.MAX_VALUE, "No such transfer.").andExpect(status().isNotFound());
        mockMvc.perform(post("/api/transfers/abc/approve").with(MANAGER)).andExpect(status().isNotFound());
    }

    // Notifications are private

    @Test
    void staffOnlySeeAndMarkTheirOwnNotifications() throws Exception {
        var match = pendingTransfer();
        approve(MANAGER, transferOf(match)).andExpect(status().isOk());
        var body = mockMvc.perform(get("/api/notifications").with(employee)).andReturn().getResponse().getContentAsString();
        long notificationId = json.readTree(body).get(0).get("id").asLong();

        mockMvc.perform(get("/api/notifications").with(MANAGER))
                .andExpect(jsonPath("$[*].id", not(hasItem((int) notificationId))));
        mockMvc.perform(post("/api/notifications/{id}/read", notificationId).with(MANAGER))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/notifications").with(CLIENT)).andExpect(status().isForbidden());

        mockMvc.perform(post("/api/notifications/{id}/read", notificationId).with(employee))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
        mockMvc.perform(get("/api/notifications").with(employee)).andExpect(jsonPath("$[0].read").value(true));
    }
}
