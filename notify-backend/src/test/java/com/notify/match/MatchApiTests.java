package com.notify.match;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import com.notify.account.UserAccount;
import com.notify.account.UserAccountRepository;
import com.notify.notice.ObituaryNotice;
import com.notify.notice.ObituaryNoticeRepository;
import com.notify.security.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real MVC, security, Flyway and PostgreSQL path for NTF-46. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class MatchApiTests {
    private static final AtomicLong NEXT_CASE_NUMBER = new AtomicLong(1042);
    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired MockMvc mvc;
    @Autowired ObituaryNoticeRepository notices;
    @Autowired ClientRecordRepository clients;
    @Autowired CandidateMatchRepository matches;
    @Autowired MatchDecisionRepository history;
    @Autowired UserAccountRepository accounts;
    @MockitoBean JwtDecoder jwtDecoder;

    @Test
    void employeeAndManagerCanReadComparedFieldsAndClientCannot() throws Exception {
        var match = sample(94);
        for (String role : new String[]{"EMPLOYEE", "MANAGER"}) {
            mvc.perform(get(path(match)).with(user("reviewer").roles(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.caseNumber").value(match.getCaseNumber()))
                    .andExpect(jsonPath("$.score").value(94))
                    .andExpect(jsonPath("$.strength").value("STRONG"))
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.client.policyNumber").isNotEmpty())
                    .andExpect(jsonPath("$.notice.newspaper").value("La Presse"))
                    .andExpect(jsonPath("$.notice.sourceUrl").value(startsWith("https://example.com/notice/")))
                    .andExpect(jsonPath("$.notice.noticeText").value("Fictional notice"))
                    .andExpect(jsonPath("$.comparedFields[0].result").value("AGREES"))
                    .andExpect(jsonPath("$.comparedFields[1].noticeValue").value("1948-03-12 (age 78)"))
                    .andExpect(jsonPath("$.comparedFields[3].result").value("NEEDS_REVIEW"))
                    .andExpect(jsonPath("$.comparedFields[3].hint").value(MatchComparisonService.SPOUSE_HINT))
                    .andExpect(jsonPath("$.comparedFields[4].result").value("NO_INFORMATION"));
        }
        mvc.perform(get(path(match)).with(user("client").roles("CLIENT"))).andExpect(status().isForbidden());
        mvc.perform(get(path(match))).andExpect(status().isUnauthorized());
        mvc.perform(post(path(match) + "/decision").with(user("client").roles("CLIENT"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"NOT_SURE\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(path(match) + "/decision").contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"NOT_SURE\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownMatchReturns404AndStrengthBoundariesAreVisible() throws Exception {
        mvc.perform(get("/api/matches/" + UUID.randomUUID()).with(user("employee").roles("EMPLOYEE")))
                .andExpect(status().isNotFound());
        int[] scores = {59, 60, 89, 90};
        String[] strengths = {"WEAK", "POSSIBLE", "POSSIBLE", "STRONG"};
        for (int index = 0; index < scores.length; index++) {
            var match = sample(scores[index]);
            mvc.perform(get(path(match)).with(user("employee").roles("EMPLOYEE")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.strength").value(strengths[index]));
        }
    }

    @Test
    void differentPersonDismissesAndSecondFinalDecisionConflicts() throws Exception {
        var match = sample(41);
        mvc.perform(post(path(match) + "/decision").with(user("employee-123").roles("EMPLOYEE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"DIFFERENT_PERSON\",\"reason\":\"Different birth year\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISMISSED"))
                .andExpect(jsonPath("$.decisionReason").value("Different birth year"))
                .andExpect(jsonPath("$.decidedBy").value("employee-123"))
                .andExpect(jsonPath("$.decidedByName").value("employee-123"))
                .andExpect(jsonPath("$.decidedAt").isNotEmpty());
        assertThat(history.countByMatch_Id(match.getId())).isEqualTo(1);
        mvc.perform(post(path(match) + "/decision").with(user("manager").roles("MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"SAME_PERSON\"}"))
                .andExpect(status().isConflict());
        assertThat(history.countByMatch_Id(match.getId())).isEqualTo(1);
    }

    @Test
    void decisionShowsAccountNameWhileKeepingAuthSubjectInHistory() throws Exception {
        var subject = "auth0|" + UUID.randomUUID();
        accounts.save(new UserAccount(UUID.randomUUID(), subject, "Marie Dubois",
                UUID.randomUUID() + "@example.com", Role.EMPLOYEE, UserAccount.Language.EN,
                Set.of(), Instant.now()));
        var match = sample(94);
        mvc.perform(post(path(match) + "/decision").with(user(subject).roles("EMPLOYEE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"SAME_PERSON\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decidedBy").value(subject))
                .andExpect(jsonPath("$.decidedByName").value("Marie Dubois"));
        mvc.perform(get(path(match)).with(user(subject).roles("EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decidedBy").value(subject))
                .andExpect(jsonPath("$.decidedByName").value("Marie Dubois"));
        assertThat(history.countByMatch_Id(match.getId())).isEqualTo(1);
    }

    @Test
    void samePersonConfirmsButNotSureKeepsPendingAndWritesHistory() throws Exception {
        var uncertain = sample(60);
        mvc.perform(post(path(uncertain) + "/decision").with(user("employee").roles("EMPLOYEE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"NOT_SURE\",\"reason\":\"Need another record\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.decisionReason").value("Need another record"));
        assertThat(history.countByMatch_Id(uncertain.getId())).isEqualTo(1);
        mvc.perform(post(path(uncertain) + "/decision").with(user("manager").roles("MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"SAME_PERSON\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(history.countByMatch_Id(uncertain.getId())).isEqualTo(2);
    }

    @Test
    void invalidDecisionAndLongReasonReturn400WithoutHistory() throws Exception {
        var match = sample(41);
        for (String body : new String[]{"{\"decision\":\"UNKNOWN\"}", "{}",
                "{\"decision\":\"NOT_SURE\",\"reason\":\"" + "x".repeat(501) + "\"}"}) {
            mvc.perform(post(path(match) + "/decision").with(user("employee").roles("EMPLOYEE"))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        assertThat(history.countByMatch_Id(match.getId())).isZero();
        assertThat(matches.findById(match.getId()).orElseThrow().getStatus()).isEqualTo(CandidateMatch.Status.PENDING);
    }

    @Test
    void caseNumberMustBeUnique() {
        var first = sample(94);
        var second = sample(60);
        var duplicate = new CandidateMatch(UUID.randomUUID(), first.getCaseNumber(),
                second.getNotice(), second.getClient(), 60, null, Instant.now());
        assertThatThrownBy(() -> matches.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private CandidateMatch sample(int score) {
        var notice = notices.save(new ObituaryNotice("Jean Tremblay", 1948, LocalDate.parse("1948-03-12"),
                LocalDate.parse("2026-10-21"), "Laval", "Louise Gagnon", "La Presse",
                LocalDate.parse("2026-10-23"), "Fictional notice",
                "https://example.com/notice/" + UUID.randomUUID(), Instant.now()));
        var client = clients.save(new ClientRecord(UUID.randomUUID(),
                "L-" + UUID.randomUUID().toString().substring(0, 8), "Jean Tremblay",
                LocalDate.parse("1948-03-12"), "Laval", "Louise Tremblay",
                ClientRecord.PolicyStatus.ACTIVE, null));
        return matches.save(new CandidateMatch(UUID.randomUUID(), NEXT_CASE_NUMBER.getAndIncrement(),
                notice, client, score, null, Instant.now()));
    }

    private String path(CandidateMatch match) {
        return "/api/matches/" + match.getId();
    }
}
