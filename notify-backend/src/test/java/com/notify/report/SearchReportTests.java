package com.notify.report;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import com.notify.notice.ObituaryNotice;
import com.notify.notice.ObituaryNoticeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real PostgreSQL execution/result tracking. Review integration is explicitly unavailable. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SearchReportTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    @Autowired MockMvc mvc;
    @Autowired RecordedSearchRepository searches;
    @Autowired ObituaryNoticeRepository notices;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean JwtDecoder decoder;
    private final LocalDate day = LocalDate.parse("2026-12-11");

    private org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor staff(String subject, String role) {
        return jwt().jwt(j -> j.subject(subject)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @BeforeEach void clean() {
        searches.deleteAll();
        notices.deleteAll();
    }

    private RecordedSearch record(String subject, String instant, List<RecordedNotice> found) {
        return searches.save(new RecordedSearch(subject, Instant.parse(instant), "Synthetic index", found.size(), found));
    }

    @Test void selectedSearchesListOnlyActualSourcesAndReturnedNoticesWithStableOccurrences() throws Exception {
        var notice = new RecordedNotice(99, "Fictional Avery Example", "Synthetic publisher", day);
        var first = record("employee", "2026-12-11T05:00:00Z", List.of(notice));
        record("employee", "2026-12-12T04:59:59.999999Z", List.of(notice));
        record("employee", "2026-12-11T04:59:59Z", List.of(notice));
        record("employee", "2026-12-12T05:00:00Z", List.of(notice));
        record("another-employee", "2026-12-11T12:00:00Z", List.of(notice));
        var before = jdbc.queryForList("select * from notice_search_execution order by id");
        mvc.perform(get("/api/reports/search").param("startDate", day.toString()).param("endDate", day.toString())
                        .with(staff("employee", "EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.startDate").value(day.toString()))
                .andExpect(jsonPath("$.endDate").value(day.toString()))
                .andExpect(jsonPath("$.timezone").value("America/Toronto"))
                .andExpect(jsonPath("$.hasSearches").value(true))
                .andExpect(jsonPath("$.searches", hasSize(2)))
                .andExpect(jsonPath("$.sourcesSearched", hasSize(2)))
                .andExpect(jsonPath("$.sourcesSearched[0].searchId").value(first.getId()))
                .andExpect(jsonPath("$.sourcesSearched[0].name").value("Synthetic index"))
                .andExpect(jsonPath("$.noticesFound", hasSize(2)))
                .andExpect(jsonPath("$.noticesFound[0].fullName").value("Fictional Avery Example"))
                .andExpect(jsonPath("$.reviewsAvailable").value(false))
                .andExpect(jsonPath("$.matchesReviewed", hasSize(0)))
                .andExpect(jsonPath("$.performedBy").doesNotExist())
                .andExpect(jsonPath("$.noticesFound[0].noticeText").doesNotExist());
        assertThat(jdbc.queryForList("select * from notice_search_execution order by id")).isEqualTo(before);
    }

    @Test void noSearchesReturnsSuccessfulEmptyReportEvenWithStoredUnrelatedNotices() throws Exception {
        record("employee", "2026-12-10T12:00:00Z", List.of());
        mvc.perform(get("/api/reports/search?startDate=2026-12-11&endDate=2026-12-11")
                        .with(staff("employee", "EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasSearches").value(false))
                .andExpect(jsonPath("$.startDate").value("2026-12-11"))
                .andExpect(jsonPath("$.sourcesSearched", hasSize(0)))
                .andExpect(jsonPath("$.noticesFound", hasSize(0)))
                .andExpect(jsonPath("$.matchesReviewed", hasSize(0)));
    }

    @Test void actualStaffSearchIsRecordedIncludingZeroResultsAndReportRemainsReadOnly() throws Exception {
        notices.save(new ObituaryNotice("Fictional Avery Example", 1950, day, "Sample city", "Sample publisher", day,
                "Fictional notice body", "https://example.com/fictional", Instant.parse("2026-12-11T12:00:00Z")));
        mvc.perform(get("/api/public/notices?name=Avery").with(staff("employee", "EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/api/public/notices?name=Zzyx").with(staff("employee", "EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/public/notices?name=Avery")); // public browsing is not employee history
        mvc.perform(get("/api/public/notices?name=Avery").with(staff("client", "CLIENT")));
        mvc.perform(get("/api/public/notices?name=x").with(staff("employee", "EMPLOYEE")))
                .andExpect(status().isBadRequest());
        assertThat(searches.count()).isEqualTo(2);
        assertThat(searches.findAll()).extracting(RecordedSearch::getPerformedBy).containsOnly("employee");
        assertThat(notices.count()).isEqualTo(1);
        mvc.perform(get("/api/reports/search?startDate=2020-01-01&endDate=9999-12-31")
                        .with(staff("employee", "EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasSearches").value(true))
                .andExpect(jsonPath("$.searches", hasSize(2)))
                .andExpect(jsonPath("$.sourcesSearched", hasSize(2)))
                .andExpect(jsonPath("$.noticesFound", hasSize(1)))
                .andExpect(jsonPath("$.matchesReviewed", hasSize(0)));
        assertThat(searches.count()).isEqualTo(2);
        assertThat(notices.count()).isEqualTo(1);
    }

    @Test void zeroResultSearchIsNotAnEmptyPeriodAndManagerIsLimitedToOwnActivity() throws Exception {
        record("manager", "2026-12-11T12:00:00Z", List.of());
        record("employee", "2026-12-11T12:00:00Z", List.of(new RecordedNotice(1, "Fictional", "Sample", day)));
        mvc.perform(get("/api/reports/search?startDate=2026-12-11&endDate=2026-12-11&employeeId=employee")
                        .with(staff("manager", "MANAGER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasSearches").value(true))
                .andExpect(jsonPath("$.sourcesSearched", hasSize(1)))
                .andExpect(jsonPath("$.noticesFound", hasSize(0)));
    }

    @Test void invalidAndMissingDatesAreRejected() throws Exception {
        for (String query : List.of("endDate=2026-12-11", "startDate=2026-12-11", "startDate=bad&endDate=2026-12-11",
                "startDate=2026-02-30&endDate=2026-12-11", "startDate=2026-12-12&endDate=2026-12-11")) {
            mvc.perform(get("/api/reports/search?" + query).with(staff("employee", "EMPLOYEE")))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test void anonymousAndClientsCannotGenerateReports() throws Exception {
        mvc.perform(get("/api/reports/search?startDate=2026-12-11&endDate=2026-12-11"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/reports/search?startDate=2026-12-11&endDate=2026-12-11")
                        .with(staff("client", "CLIENT")))
                .andExpect(status().isForbidden());
    }
}
