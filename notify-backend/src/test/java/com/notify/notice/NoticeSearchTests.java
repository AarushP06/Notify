package com.notify.notice;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** NTF-44 acceptance criteria against a real PostgreSQL database. Searches need no sign-in. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class NoticeSearchTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObituaryNoticeRepository repository;

    // Required by the API security configuration (Auth0 tokens); these endpoints are public.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private long jeanId;

    @BeforeEach
    void collectedNotices() {
        repository.deleteAll();
        jeanId = repository.save(notice("Jean Tremblay", 1948, "2026-10-21", "Laval", "La Presse")).getId();
        repository.save(notice("Céline Tremblay", 1949, "2026-10-09", "Montréal", "Le Devoir"));
        repository.save(notice("Marc-André Tremblay", 1961, "2026-10-18", "Saguenay", "Le Quotidien"));
        repository.save(notice("Gilles Gagnon", 1944, "2026-10-26", "Sherbrooke", "La Tribune"));
    }

    private static ObituaryNotice notice(String name, int born, String died, String city, String newspaper) {
        return new ObituaryNotice(name, born, LocalDate.parse(died), city, newspaper,
                LocalDate.parse(died).plusDays(2), name + " passed away. " + "Loving family member. ".repeat(20),
                "https://example.com/notices/" + name.hashCode(), Instant.parse("2026-11-01T12:00:00Z"));
    }

    // Scenario 1: Search by name

    @Test
    void searchByNameListsMatchingNoticesWithNameDateAndSource() throws Exception {
        mockMvc.perform(get("/api/public/notices").param("name", "Tremblay"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Tremblay"))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.notices", hasSize(3)))
                // Most recent death first.
                .andExpect(jsonPath("$.notices[0].fullName").value("Jean Tremblay"))
                .andExpect(jsonPath("$.notices[0].id").value(jeanId))
                .andExpect(jsonPath("$.notices[0].deathDate").value("2026-10-21"))
                .andExpect(jsonPath("$.notices[0].birthYear").value(1948))
                .andExpect(jsonPath("$.notices[0].city").value("Laval"))
                .andExpect(jsonPath("$.notices[0].newspaper").value("La Presse"))
                .andExpect(jsonPath("$.notices[0].excerpt").exists())
                .andExpect(jsonPath("$.notices[1].fullName").value("Marc-André Tremblay"))
                .andExpect(jsonPath("$.notices[2].fullName").value("Céline Tremblay"));
    }

    @Test
    void searchIgnoresCaseAccentsHyphensAndWordOrder() throws Exception {
        mockMvc.perform(get("/api/public/notices").param("name", "celine TREMBLAY"))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.notices[0].fullName").value("Céline Tremblay"));
        mockMvc.perform(get("/api/public/notices").param("name", "marc andre"))
                .andExpect(jsonPath("$.notices[0].fullName").value("Marc-André Tremblay"));
        mockMvc.perform(get("/api/public/notices").param("name", "Tremblay Jean"))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.notices[0].fullName").value("Jean Tremblay"));
    }

    @Test
    void eachResultLinksToTheFullNotice() throws Exception {
        mockMvc.perform(get("/api/public/notices/{id}", jeanId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Jean Tremblay"))
                .andExpect(jsonPath("$.noticeText").value(org.hamcrest.Matchers.startsWith("Jean Tremblay passed away.")))
                .andExpect(jsonPath("$.newspaper").value("La Presse"))
                .andExpect(jsonPath("$.noticeSource").value("STORED_NOTICE"))
                .andExpect(jsonPath("$.sourceUrl").exists());
        mockMvc.perform(get("/api/public/notices/{id}", jeanId + 1000)).andExpect(status().isNotFound());
    }

    // Scenario 2: No results

    @Test
    void unknownNameGivesAnEmptyList() throws Exception {
        mockMvc.perform(get("/api/public/notices").param("name", "Zzyx Qwerty"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.notices", hasSize(0)));
    }

    @Test
    void searchNeedsAtLeastTwoLetters() throws Exception {
        for (String name : new String[]{"", " ", "T", "1"}) {
            mockMvc.perform(get("/api/public/notices").param("name", name))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Enter at least 2 letters to search."));
        }
        mockMvc.perform(get("/api/public/notices").param("name", "x".repeat(101)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void wildcardsAreSearchedAsText() throws Exception {
        mockMvc.perform(get("/api/public/notices").param("name", "%%"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/public/notices").param("name", "Tr%y"))
                .andExpect(jsonPath("$.total").value(0));
    }
}
