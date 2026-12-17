package com.notify.report;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import com.notify.match.CandidateMatchRepository;
import com.notify.match.MatchDecision;
import com.notify.match.MatchDecisionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Production review source against PostgreSQL and the merged NTF-46/40 schema. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Transactional
@Sql("/report/ntf37-review-fixture.sql")
class SearchReportReviewFixtureTests {
    private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-000000003711");
    private static final UUID SECOND = UUID.fromString("00000000-0000-0000-0000-000000003712");
    private static final Instant START = Instant.parse("2026-12-11T05:00:00Z");
    private static final Instant END = Instant.parse("2026-12-12T05:00:00Z");
    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    @Autowired RecordedSearchRepository searches;
    @Autowired CandidateMatchRepository matches;
    @Autowired MatchDecisionRepository decisions;
    @Autowired SearchReportReviewSource reviews;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;

    @Test
    void includesBothCalendarDayBoundariesAndDecisionOutcomes() {
        var first = decide(FIRST, "employee", START, MatchDecision.Decision.NOT_SURE);
        var last = decide(SECOND, "employee", END.minusNanos(1000), MatchDecision.Decision.DIFFERENT_PERSON);
        assertThat(read("employee")).extracting(SearchReportReviewSource.Review::reviewReference)
                .containsExactly(first.getId().toString(), last.getId().toString());
        assertThat(read("employee")).extracting(SearchReportReviewSource.Review::outcome)
                .containsExactly("NOT_SURE", "DIFFERENT_PERSON");
    }

    @Test
    void excludesDecisionsBeforeStartAndAtExclusiveEnd() {
        decide(FIRST, "employee", START.minusNanos(1000), MatchDecision.Decision.NOT_SURE);
        decide(FIRST, "employee", END, MatchDecision.Decision.SAME_PERSON);
        assertThat(read("employee")).isEmpty();
    }

    @Test
    void scopesDecisionsToTheAuthenticatedEmployeeEvenWhenEmployeeIdIsSupplied() throws Exception {
        decide(FIRST, "another-employee", START, MatchDecision.Decision.NOT_SURE);
        decide(SECOND, "employee", START, MatchDecision.Decision.SAME_PERSON);
        assertThat(read("manager")).isEmpty();
        mvc.perform(get("/api/reports/search?startDate=2026-12-11&endDate=2026-12-11&employeeId=another-employee")
                        .with(jwt().jwt(j -> j.subject("employee"))
                                .authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchesReviewed", hasSize(1)))
                .andExpect(jsonPath("$.matchesReviewed[0].matchReference").value(SECOND.toString()))
                .andExpect(jsonPath("$.matchesReviewed[0].outcome").value("SAME_PERSON"));
    }

    @Test
    void preservesRepeatedDecisionsWithoutMultiplyingThemBySearchOccurrencesOrReviewRecords() {
        var first = decide(FIRST, "employee", START, MatchDecision.Decision.NOT_SURE);
        var second = decide(FIRST, "employee", START, MatchDecision.Decision.NOT_SURE);
        var third = decide(SECOND, "employee", START.plusSeconds(1), MatchDecision.Decision.DIFFERENT_PERSON);
        recordSearch();
        recordSearch();
        assertThat(read("employee")).extracting(SearchReportReviewSource.Review::reviewReference)
                .containsExactly(first.getId().toString(), second.getId().toString(), third.getId().toString());
    }

    @Test
    void candidateAndInvestigationRecordsAloneDoNotCountAsReviewedMatches() {
        var batch = reviews.read("employee", START, END);
        assertThat(batch.available()).isTrue();
        assertThat(batch.reviews()).isEmpty();
    }

    @Test
    void generatedReportListsActualDecisionsSourcesAndNoticesWithoutModifyingHistory() throws Exception {
        var search = recordSearch();
        var decision = decide(FIRST, "employee", START, MatchDecision.Decision.NOT_SURE);
        var before = jdbc.queryForList("select * from match_decision order by id");
        mvc.perform(get("/api/reports/search?startDate=2026-12-11&endDate=2026-12-11")
                        .with(jwt().jwt(j -> j.subject("employee"))
                                .authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.sourcesSearched", hasSize(1)))
                .andExpect(jsonPath("$.sourcesSearched[0].searchId").value(search.getId()))
                .andExpect(jsonPath("$.sourcesSearched[0].name").value("Collected obituary notice index"))
                .andExpect(jsonPath("$.noticesFound[0].noticeId").value(37001))
                .andExpect(jsonPath("$.noticesFound[0].fullName").value("Fictional Avery Example"))
                .andExpect(jsonPath("$.reviewsAvailable").value(true))
                .andExpect(jsonPath("$.matchesReviewed", hasSize(1)))
                .andExpect(jsonPath("$.matchesReviewed[0].reviewReference").value(decision.getId().toString()))
                .andExpect(jsonPath("$.matchesReviewed[0].syntheticClientReference").value("00000000-0000-0000-0000-000000003701"))
                .andExpect(jsonPath("$.matchesReviewed[0].outcome").value("NOT_SURE"))
                .andExpect(jsonPath("$.matchesReviewed[0].searchId").doesNotExist())
                .andExpect(jsonPath("$.matchesReviewed[0].reason").doesNotExist())
                .andExpect(jsonPath("$.matchesReviewed[0].decidedBy").doesNotExist());
        assertThat(jdbc.queryForList("select * from match_decision order by id")).isEqualTo(before);
        assertThat(searches.count()).isEqualTo(1);
    }

    private List<SearchReportReviewSource.Review> read(String subject) {
        return reviews.read(subject, START, END).reviews();
    }

    private MatchDecision decide(UUID match, String subject, Instant at, MatchDecision.Decision decision) {
        return decisions.saveAndFlush(new MatchDecision(matches.findById(match).orElseThrow(), decision,
                "Private decision reason", at, subject));
    }

    private RecordedSearch recordSearch() {
        return searches.saveAndFlush(new RecordedSearch("employee", START, "Collected obituary notice index", 1,
                List.of(new RecordedNotice(37001, "Fictional Avery Example", "Fixture publisher", LocalDate.parse("2026-12-10")))));
    }
}
