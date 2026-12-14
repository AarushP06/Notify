package com.notify.report;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Persisted synthetic review contract verification only. This is NOT NTF-46 integration.
 * The fixture table and adapter exist solely in this isolated test, never in production migrations.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(SearchReportReviewFixtureTests.FixtureAdapter.class)
class SearchReportReviewFixtureTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    @Autowired RecordedSearchRepository searches;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;

    @Test
    @Sql("/report/ntf37-review-fixture.sql")
    void generatedReportListsPersistedSearchSourceNoticeAndActualReviewFixtureWithoutModifications() throws Exception {
        var selected = searches.save(new RecordedSearch("fixture-employee", Instant.parse("2026-12-11T12:00:00Z"),
                "Fictional searched index", 1, List.of(new RecordedNotice(37, "Fictional Avery Example", "Fixture publisher",
                LocalDate.parse("2026-12-10")))));
        var outside = searches.save(new RecordedSearch("fixture-employee", Instant.parse("2026-12-10T12:00:00Z"),
                "Outside period", 0, List.of()));
        insert("reviewed", selected.getId(), "fixture-employee", "2026-12-11T22:00:00Z", "DISMISSED");
        insert("later", selected.getId(), "fixture-employee", "2026-12-12T05:00:00Z", "DISMISSED");
        insert("other-search", outside.getId(), "fixture-employee", "2026-12-11T22:00:00Z", "DISMISSED");
        insert("other-employee", selected.getId(), "another-employee", "2026-12-11T22:00:00Z", "DISMISSED");
        insert("unreviewed", selected.getId(), "fixture-employee", null, null);
        var before = jdbc.queryForList("select * from ntf37_review_fixture order by reference");
        mvc.perform(get("/api/reports/search?startDate=2026-12-11&endDate=2026-12-11")
                        .with(jwt().jwt(j -> j.subject("fixture-employee"))
                                .authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value("2026-12-11"))
                .andExpect(jsonPath("$.endDate").value("2026-12-11"))
                .andExpect(jsonPath("$.sourcesSearched", hasSize(1)))
                .andExpect(jsonPath("$.sourcesSearched[0].name").value("Fictional searched index"))
                .andExpect(jsonPath("$.noticesFound[0].noticeId").value(37))
                .andExpect(jsonPath("$.noticesFound[0].fullName").value("Fictional Avery Example"))
                .andExpect(jsonPath("$.reviewsAvailable").value(true))
                .andExpect(jsonPath("$.matchesReviewed", hasSize(1)))
                .andExpect(jsonPath("$.matchesReviewed[0].reviewReference").value("reviewed"))
                .andExpect(jsonPath("$.matchesReviewed[0].syntheticClientReference").value("SYN-001"))
                .andExpect(jsonPath("$.matchesReviewed[0].outcome").value("DISMISSED"));
        assertThat(jdbc.queryForList("select * from ntf37_review_fixture order by reference")).isEqualTo(before);
        assertThat(searches.count()).isEqualTo(2);
    }

    void insert(String reference, long searchId, String subject, String time, String outcome) {
        jdbc.update("insert into ntf37_review_fixture values (?, ?, ?, ?, ?, ?, ?)", reference, searchId, subject,
                "MATCH-SYNTHETIC", "SYN-001", time == null ? null : Timestamp.from(Instant.parse(time)), outcome);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixtureAdapter {
        @Bean @Primary
        SearchReportReviewSource persistedSyntheticReviews(JdbcTemplate jdbc) {
            var query = new NamedParameterJdbcTemplate(jdbc);
            return (ids, subject, start, end) -> new SearchReportReviewSource.ReviewBatch(true, ids.isEmpty() ? List.of()
                    : query.query("""
                    select * from ntf37_review_fixture where search_id in (:ids) and performed_by = :subject
                    and reviewed_at >= :start and reviewed_at < :end order by reviewed_at, reference
                    """, Map.of("ids", ids, "subject", subject, "start", Timestamp.from(start), "end", Timestamp.from(end)),
                    (rs, row) -> new SearchReportReviewSource.Review(rs.getString("reference"), rs.getLong("search_id"),
                            rs.getString("match_reference"), rs.getString("synthetic_client_reference"),
                            rs.getTimestamp("reviewed_at").toInstant(), rs.getString("outcome"))));
        }
    }
}
