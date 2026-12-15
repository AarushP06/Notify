package com.notify.collection;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import com.notify.notice.ObituaryNoticeRepository;
import org.junit.jupiter.api.BeforeEach;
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
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** NTF-48 acceptance criteria against a real PostgreSQL database. */
@SpringBootTest(properties = "notify.collection.scheduler-enabled=false")
@AutoConfigureMockMvc
@Testcontainers
class CollectionScheduleTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static final RequestPostProcessor EMPLOYEE = user("Avery Employee").roles("EMPLOYEE");
    private static final RequestPostProcessor MANAGER = user("Morgan Manager").roles("MANAGER");
    private static final RequestPostProcessor CLIENT = user("Casey Client").roles("CLIENT");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CollectionScheduleRepository schedules;

    @Autowired
    private CollectionRunRepository runs;

    @Autowired
    private CollectionRunSourceRepository runSources;

    @Autowired
    private ObituarySourceRepository sources;

    @Autowired
    private ObituaryNoticeRepository notices;

    @Autowired
    private NoticeCollector collector;

    @Autowired
    private CollectionScheduler scheduler;

    @MockitoBean
    private NoticeFeed feed;

    // Required by the API security configuration (Auth0 tokens); these tests sign in directly.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void empty() {
        runSources.deleteAll();
        runs.deleteAll();
        notices.deleteAll();
        sources.deleteAll();
        schedules.deleteAll();
    }

    private ResultActions save(RequestPostProcessor as, String body) throws Exception {
        return mockMvc.perform(put("/api/collection-schedule").with(as)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    // Scenario 2: configure the collection time

    @Test
    void noScheduleUntilAnEmployeeSavesOne() throws Exception {
        mockMvc.perform(get("/api/collection-schedule").with(EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.schedule").value(nullValue()))
                .andExpect(jsonPath("$.timezone").value("America/Toronto"))
                .andExpect(jsonPath("$.recentRuns", hasSize(0)));
    }

    @Test
    void employeeSavesACollectionTime() throws Exception {
        save(EMPLOYEE, """
                {"runTime": "06:00"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedule.runTime").value("06:00"))
                .andExpect(jsonPath("$.schedule.savedBy").value("Avery Employee"))
                .andExpect(jsonPath("$.schedule.nextRunAt").isNotEmpty());

        mockMvc.perform(get("/api/collection-schedule").with(EMPLOYEE))
                .andExpect(jsonPath("$.schedule.runTime").value("06:00"));
        assertThat(schedules.findAll()).singleElement()
                .satisfies(schedule -> assertThat(schedule.getRunTime()).isEqualTo(LocalTime.of(6, 0)));
    }

    @Test
    void theEmployeeCanModifyTheScheduledTime() throws Exception {
        save(EMPLOYEE, "{\"runTime\": \"06:00\"}").andExpect(status().isOk());
        save(MANAGER, "{\"runTime\": \"21:45\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedule.runTime").value("21:45"))
                .andExpect(jsonPath("$.schedule.savedBy").value("Morgan Manager"));

        // Still one schedule: the time was changed, not added.
        assertThat(schedules.findAll()).singleElement()
                .satisfies(schedule -> assertThat(schedule.getRunTime()).isEqualTo(LocalTime.of(21, 45)));
    }

    @Test
    void anInvalidTimeIsRefusedAndNothingIsSaved() throws Exception {
        for (String body : List.of("{\"runTime\": \"24:00\"}", "{\"runTime\": \"6am\"}", "{\"runTime\": \"\"}",
                "{}", "not json")) {
            save(EMPLOYEE, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.runTime").isNotEmpty());
        }
        assertThat(schedules.count()).isZero();
    }

    @Test
    void onlyStaffCanSeeOrChangeTheSchedule() throws Exception {
        mockMvc.perform(get("/api/collection-schedule")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/collection-schedule").with(CLIENT)).andExpect(status().isForbidden());
        save(CLIENT, "{\"runTime\": \"06:00\"}").andExpect(status().isForbidden());
        assertThat(schedules.count()).isZero();
    }

    // Scenario 1: scheduled run

    @Test
    void aRunCollectsNewNoticesFromEachActiveSourceAndIsRecorded() throws Exception {
        var presse = sources.save(new ObituarySource("La Presse", "https://feeds.example.com/la-presse", true,
                Instant.now()));
        var paused = sources.save(new ObituarySource("Le Devoir", "https://feeds.example.com/le-devoir", false,
                Instant.now()));
        when(feed.fetch(org.mockito.ArgumentMatchers.argThat(source -> source.getId().equals(presse.getId()))))
                .thenReturn(List.of(notice("Jean Tremblay", "https://lapresse.example.com/n/1"),
                        notice("Lise Morin", "https://lapresse.example.com/n/2")));

        CollectionRun first = collector.collect().orElseThrow();
        CollectionRun second = collector.collect().orElseThrow();

        assertThat(first.getStatus()).isEqualTo(CollectionRunStatus.COMPLETED);
        assertThat(first.getNoticesCollected()).isEqualTo(2);
        assertThat(first.getEndedAt()).isAfterOrEqualTo(first.getStartedAt());
        assertThat(second.getNoticesCollected()).isZero();
        assertThat(notices.count()).isEqualTo(2);
        assertThat(notices.findAll()).allSatisfy(notice -> {
            assertThat(notice.getSourceId()).isEqualTo(presse.getId());
            assertThat(notice.getNewspaper()).isEqualTo("La Presse");
        });
        assertThat(runSources.findByRunIdOrderByIdAsc(first.getId())).extracting(CollectionRunSource::getSourceId)
                .containsExactly(presse.getId()).doesNotContain(paused.getId());

        // Collected notices are found by the NTF-44 search.
        mockMvc.perform(get("/api/public/notices").param("name", "Tremblay"))
                .andExpect(jsonPath("$.total").value(1));

        // Staff see the recorded runs, most recent first, with start, end and number of notices.
        mockMvc.perform(get("/api/collection-schedule").with(EMPLOYEE))
                .andExpect(jsonPath("$.activeSources").value(1))
                .andExpect(jsonPath("$.recentRuns", hasSize(2)))
                .andExpect(jsonPath("$.recentRuns[0].id").value(second.getId()))
                .andExpect(jsonPath("$.recentRuns[1].noticesCollected").value(2))
                .andExpect(jsonPath("$.recentRuns[1].startedAt").isNotEmpty())
                .andExpect(jsonPath("$.recentRuns[1].endedAt").isNotEmpty())
                .andExpect(jsonPath("$.recentRuns[1].status").value("COMPLETED"));
    }

    @Test
    void aRunShowsEachSourceResultAndTheNoticesItCollected() throws Exception {
        var presse = sources.save(new ObituarySource("La Presse", "https://feeds.example.com/la-presse", true,
                Instant.now()));
        var legacy = sources.save(new ObituarySource("Legacy.com", "https://feeds.example.com/legacy", true,
                Instant.now()));
        when(feed.fetch(org.mockito.ArgumentMatchers.argThat(source -> source != null
                && source.getId().equals(presse.getId()))))
                .thenReturn(List.of(notice("Lise Morin", "https://lapresse.example.com/n/7"),
                        notice("Jean Tremblay", "https://lapresse.example.com/n/8")));
        when(feed.fetch(org.mockito.ArgumentMatchers.argThat(source -> source != null
                && source.getId().equals(legacy.getId()))))
                .thenThrow(new NoticeFeedException("The source answered with HTTP 503.", null));

        CollectionRun run = collector.collect().orElseThrow();

        mockMvc.perform(get("/api/collection-schedule/runs/{id}", run.getId()).with(EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.run.status").value("COMPLETED_WITH_ERRORS"))
                .andExpect(jsonPath("$.sources", hasSize(2)))
                .andExpect(jsonPath("$.sources[?(@.sourceName == 'Legacy.com')].error")
                        .value("The source answered with HTTP 503."))
                .andExpect(jsonPath("$.sources[?(@.sourceName == 'La Presse')].noticesCollected").value(2))
                .andExpect(jsonPath("$.notices", hasSize(2)))
                .andExpect(jsonPath("$.notices[0].fullName").value("Jean Tremblay"))
                .andExpect(jsonPath("$.notices[0].newspaper").value("La Presse"))
                .andExpect(jsonPath("$.notices[0].id").isNumber());

        mockMvc.perform(get("/api/collection-schedule/runs/{id}", run.getId() + 1000).with(EMPLOYEE))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/collection-schedule/runs/{id}", run.getId()).with(CLIENT))
                .andExpect(status().isForbidden());
    }

    @Test
    void aRunCutOffByARestartIsMarkedFailedSoCollectNowWorksAgain() throws Exception {
        // A run that was still RUNNING when the application stopped.
        runs.save(new CollectionRun(Instant.now().minusSeconds(600)));
        mockMvc.perform(post("/api/collection-schedule/runs").with(EMPLOYEE))
                .andExpect(status().isConflict());

        scheduler.start();

        assertThat(runs.findAll()).singleElement().satisfies(run -> {
            assertThat(run.getStatus()).isEqualTo(CollectionRunStatus.FAILED);
            assertThat(run.getEndedAt()).isNotNull();
        });
        mockMvc.perform(post("/api/collection-schedule/runs").with(EMPLOYEE))
                .andExpect(status().isAccepted());
        long deadline = System.currentTimeMillis() + 10_000;
        while ((runs.count() < 2 || runs.existsByStatus(CollectionRunStatus.RUNNING))
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
    }

    @Test
    void staffCanStartACollectionNow() throws Exception {
        mockMvc.perform(post("/api/collection-schedule/runs").with(EMPLOYEE))
                .andExpect(status().isAccepted());

        // The run happens in the background and is recorded like a scheduled one.
        long deadline = System.currentTimeMillis() + 10_000;
        while ((runs.count() == 0 || runs.existsByStatus(CollectionRunStatus.RUNNING))
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        assertThat(runs.findAll()).singleElement()
                .satisfies(run -> assertThat(run.getStatus()).isEqualTo(CollectionRunStatus.COMPLETED));
        mockMvc.perform(post("/api/collection-schedule/runs").with(CLIENT))
                .andExpect(status().isForbidden());
    }

    private static CollectedNotice notice(String name, String url) {
        return new CollectedNotice(name, 1948, LocalDate.parse("2026-12-13"), "Laval", LocalDate.parse("2026-12-14"),
                name + " passed away on December 13, 2026.", url);
    }
}
