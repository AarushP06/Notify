package com.notify.statistics;

import com.notify.security.SecurityConfiguration;
import java.time.LocalDate;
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
        when(repository.overview(Period.THIRTY_DAYS))
                .thenReturn(new StatisticsRepository.Counts(42, 9, 3, LocalDate.of(2026, 12, 5)));

        mockMvc.perform(get("/api/statistics/overview").with(user("Avery").roles("EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collectedNotices").value(42))
                .andExpect(jsonPath("$.candidateMatches").value(9))
                .andExpect(jsonPath("$.openInvestigations").value(3))
                .andExpect(jsonPath("$.lastUpdated").value("2026-12-05"))
                .andExpect(jsonPath("$.hasData").value(true));
        verify(repository).overview(Period.THIRTY_DAYS);
    }

    @Test
    void managerCanSelectSevenOrNinetyDays() throws Exception {
        when(repository.overview(Period.SEVEN_DAYS))
                .thenReturn(new StatisticsRepository.Counts(2, 1, 0, LocalDate.of(2026, 12, 6)));
        when(repository.overview(Period.NINETY_DAYS))
                .thenReturn(new StatisticsRepository.Counts(20, 4, 1, LocalDate.of(2026, 12, 6)));
        mockMvc.perform(get("/api/statistics/overview?period=7d").with(user("Morgan").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collectedNotices").value(2));
        mockMvc.perform(get("/api/statistics/overview?period=90d").with(user("Morgan").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collectedNotices").value(20));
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
        when(repository.overview(Period.THIRTY_DAYS))
                .thenReturn(new StatisticsRepository.Counts(0, 0, 0, null));
        mockMvc.perform(get("/api/statistics/overview").with(user("Avery").roles("EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collectedNotices").value(0))
                .andExpect(jsonPath("$.candidateMatches").value(0))
                .andExpect(jsonPath("$.openInvestigations").value(0))
                .andExpect(jsonPath("$.lastUpdated").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.hasData").value(false));
    }

    @Test
    void temporaryRepositoryReturnsZeroUntilE02AndE03() {
        var counts = new EmptyStatisticsRepository().overview(Period.THIRTY_DAYS);
        org.assertj.core.api.Assertions.assertThat(counts)
                .isEqualTo(new StatisticsRepository.Counts(0, 0, 0, null));
    }
}
