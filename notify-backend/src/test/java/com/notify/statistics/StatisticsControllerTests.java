package com.notify.statistics;

import com.notify.security.SecurityConfiguration;
import com.notify.security.Role;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(StatisticsController.class)
@Import(SecurityConfiguration.class)
class StatisticsControllerTests {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StatisticsRepository repository;

    @Test
    void employeeSeesTotalsAndLastUpdatedForDefaultPeriod() throws Exception {
        when(repository.overview(Period.THIRTY_DAYS, Role.EMPLOYEE))
                .thenReturn(sampleCounts(42, 9, 3, LocalDate.of(2026, 12, 5)));

        mockMvc.perform(get("/api/statistics/overview").with(user("Avery").roles("EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collectedNotices").value(42))
                .andExpect(jsonPath("$.candidateMatches").value(9))
                .andExpect(jsonPath("$.openInvestigations").value(3))
                .andExpect(jsonPath("$.lastUpdated").value("2026-12-05"))
                .andExpect(jsonPath("$.avgDaysToClose").value(3.8))
                .andExpect(jsonPath("$.previousCollectedNotices").value(40))
                .andExpect(jsonPath("$.previousCandidateMatches").value(8))
                .andExpect(jsonPath("$.previousOpenInvestigations").value(2))
                .andExpect(jsonPath("$.previousAvgDaysToClose").value(4.2))
                .andExpect(jsonPath("$.series[0].date").value("2026-12-05"))
                .andExpect(jsonPath("$.series[0].notices").value(42))
                .andExpect(jsonPath("$.series[0].matches").value(9))
                .andExpect(jsonPath("$.casesAssigned").value(31))
                .andExpect(jsonPath("$.casesClosed").value(27))
                .andExpect(jsonPath("$.deathConfirmed").value(18))
                .andExpect(jsonPath("$.series[0].assigned").value(31))
                .andExpect(jsonPath("$.series[0].closed").value(27))
                .andExpect(jsonPath("$.matchBreakdown.transferred").value(16))
                .andExpect(jsonPath("$.funnel.matchesAssigned").value(9))
                .andExpect(jsonPath("$.hasData").value(true))
                .andExpect(jsonPath("$.sample").value(true));
        verify(repository).overview(Period.THIRTY_DAYS, Role.EMPLOYEE);
    }

    @Test
    void managerCanSelectSevenOrNinetyDays() throws Exception {
        when(repository.overview(Period.SEVEN_DAYS, Role.MANAGER))
                .thenReturn(sampleCounts(2, 1, 0, LocalDate.of(2026, 12, 6)));
        when(repository.overview(Period.NINETY_DAYS, Role.MANAGER))
                .thenReturn(sampleCounts(20, 4, 1, LocalDate.of(2026, 12, 6)));
        mockMvc.perform(get("/api/statistics/overview?period=7d").with(user("Morgan").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collectedNotices").value(2));
        mockMvc.perform(get("/api/statistics/overview?period=90d").with(user("Morgan").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collectedNotices").value(20));
    }

    @Test
    void managerReceivesTeamOverviewAndSourceIssue() throws Exception {
        var counts = sampleCounts(1284, 212, 27, LocalDate.of(2026, 10, 29));
        counts = new StatisticsRepository.Counts(counts.collectedNotices(), counts.candidateMatches(),
                counts.openInvestigations(), 4.2, counts.previousCollectedNotices(),
                counts.previousCandidateMatches(), counts.previousOpenInvestigations(),
                counts.previousAvgDaysToClose(), counts.casesAssigned(), counts.casesClosed(),
                94, counts.previousCasesAssigned(), counts.previousCasesClosed(),
                counts.previousDeathConfirmed(), counts.series(),
                new StatisticsRepository.MatchBreakdown(86, 8, 60, 34, 24),
                new StatisticsRepository.Funnel(212, 188, 94, 86), counts.previousFunnel(),
                counts.lastUpdated(), true,
                new StatisticsRepository.SourceIssue("Legacy.com", LocalDate.of(2026, 10, 28)));
        when(repository.overview(Period.THIRTY_DAYS, Role.MANAGER)).thenReturn(counts);
        mockMvc.perform(get("/api/statistics/overview").with(user("Morgan").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collectedNotices").value(1284))
                .andExpect(jsonPath("$.candidateMatches").value(212))
                .andExpect(jsonPath("$.deathConfirmed").value(94))
                .andExpect(jsonPath("$.sourceIssue.source").value("Legacy.com"))
                .andExpect(jsonPath("$.sourceIssue.date").value("2026-10-28"));
        verify(repository).overview(Period.THIRTY_DAYS, Role.MANAGER);
    }

    @Test
    void clientIsForbiddenAndVisitorMustSignIn() throws Exception {
        mockMvc.perform(get("/api/statistics/overview").with(user("Casey").roles("CLIENT")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/statistics/overview"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidPeriodIsBadRequest() throws Exception {
        for (String value : new String[]{"1d", "", "30D"}) {
            mockMvc.perform(get("/api/statistics/overview").param("period", value)
                            .with(user("Avery").roles("EMPLOYEE")))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void noCollectedNoticesMeansNoData() throws Exception {
        when(repository.overview(Period.THIRTY_DAYS, Role.EMPLOYEE))
                .thenReturn(emptyCounts());
        mockMvc.perform(get("/api/statistics/overview").with(user("Avery").roles("EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collectedNotices").value(0))
                .andExpect(jsonPath("$.candidateMatches").value(0))
                .andExpect(jsonPath("$.openInvestigations").value(0))
                .andExpect(jsonPath("$.lastUpdated").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.avgDaysToClose").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.previousCollectedNotices").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.previousCandidateMatches").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.previousOpenInvestigations").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.previousAvgDaysToClose").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.series").isEmpty())
                .andExpect(jsonPath("$.casesAssigned").value(0))
                .andExpect(jsonPath("$.casesClosed").value(0))
                .andExpect(jsonPath("$.deathConfirmed").value(0))
                .andExpect(jsonPath("$.matchBreakdown.transferred").value(0))
                .andExpect(jsonPath("$.funnel.matchesAssigned").value(0))
                .andExpect(jsonPath("$.previousFunnel").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.hasData").value(false))
                .andExpect(jsonPath("$.sample").value(false));
    }

    @Test
    void temporaryRepositoryReturnsZeroUntilE02AndE03() {
        var counts = new EmptyStatisticsRepository().overview(Period.THIRTY_DAYS, Role.EMPLOYEE);
        org.assertj.core.api.Assertions.assertThat(counts)
                .isEqualTo(emptyCounts());
    }

    private static StatisticsRepository.Counts sampleCounts(long notices, long matches, long open, LocalDate date) {
        return new StatisticsRepository.Counts(notices, matches, open, 3.8,
                40L, 8L, 2L, 4.2, 31, 27, 18, 27L, 24L, 16L,
                List.of(new StatisticsRepository.Point(date, date, notices, matches, 31, 27, 18)),
                new StatisticsRepository.MatchBreakdown(16, 2, 15, 3, 2),
                new StatisticsRepository.Funnel(matches, 8, 18, 16),
                new StatisticsRepository.Funnel(8, 7, 16, 14), date, true, null);
    }

    private static StatisticsRepository.Counts emptyCounts() {
        return new StatisticsRepository.Counts(0, 0, 0, null, null, null, null, null,
                0, 0, 0, null, null, null, List.of(),
                new StatisticsRepository.MatchBreakdown(0, 0, 0, 0, 0),
                new StatisticsRepository.Funnel(0, 0, 0, 0), null, null, false, null);
    }
}
