package com.notify.notice;

import com.notify.client.ClientAccountRepository;
import com.notify.account.UserAccountRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real Flyway/PostgreSQL notice queries. Account repositories are forbidden dependencies in this path. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
class ClientMatchTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean ObituaryNoticeRepository notices;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean ClientAccountRepository accounts;
    @MockitoBean UserAccountRepository staffAccounts;

    @BeforeEach void fixtures() {
        notices.deleteAll();
        notices.saveAllAndFlush(List.of(
                ClientMatchingRulesTests.notice("Jean Tremblay", 1948, "Laval"),
                ClientMatchingRulesTests.notice("Céline Tremblay", 1949, "Montréal"),
                ClientMatchingRulesTests.notice("Lucien Gagnon", null, null)));
        jdbc.update("INSERT INTO client_account(auth_subject,first_name,last_name,phone_number,created_at) "
                + "VALUES ('auth0|ntf45-account-sentinel','Portal','Sentinel','TEST-PRIVATE',now()) "
                + "ON CONFLICT (auth_subject) DO NOTHING");
        clearInvocations(notices, accounts, staffAccounts);
    }

    @Test void employeeGetsActualPersistedNoticesAndSeparateAmbiguousAndConflictingSamples() throws Exception {
        mvc.perform(get("/api/client-matches").param("name", " jean ").with(user("Employee").roles("EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.syntheticClients").value(true))
                .andExpect(jsonPath("$.total").value(3)).andExpect(jsonPath("$.matches", hasSize(3)))
                .andExpect(jsonPath("$.matches[0].client.id").value("SYN-001"))
                .andExpect(jsonPath("$.matches[0].notice.fullName").value("Jean Tremblay"))
                .andExpect(jsonPath("$.matches[0].status").value("POTENTIAL_MATCH"))
                .andExpect(jsonPath("$.matches[0].matchingAttributes", hasSize(3)))
                .andExpect(jsonPath("$.matches[2].status").value("AMBIGUOUS"))
                .andExpect(jsonPath("$.conflicts", hasSize(2)))
                .andExpect(jsonPath("$.conflicts[0].conflictingAttributes[0]").value("BIRTH_YEAR"));
        verify(notices).findBySearchNameContainingOrderByDeathDateDescIdDesc(eq("jean"), any());
        verifyNoInteractions(accounts, staffAccounts);
    }

    @Test void olderMatchingNoticeIsFoundBeyondBothPublicSearchLimits() throws Exception {
        // None of these newer candidates matches a sample client's full name.
        jdbc.update("""
                INSERT INTO obituary_notice(full_name, birth_year, death_date, city, newspaper, published_on,
                    notice_text, source_url, collected_at)
                SELECT 'Jean Fictional ' || n, 1980, DATE '2026-12-01', 'Laval', 'Synthetic publisher',
                    DATE '2026-12-02', 'Synthetic pagination fixture', NULL, now()
                FROM generate_series(1, 501) AS n
                """);
        mvc.perform(get("/api/client-matches").param("name", "Jean").with(user("Employee").roles("EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.noticesSearched").value(502))
                .andExpect(jsonPath("$.noticeTotal").value(502))
                .andExpect(jsonPath("$.matches", hasSize(3)))
                .andExpect(jsonPath("$.conflicts", hasSize(2)));
        verify(notices, times(2)).findBySearchNameContainingOrderByDeathDateDescIdDesc(eq("jean"), any());
        verify(notices, never()).findTop500BySearchNameContainingOrderByDeathDateDescIdDesc(anyString());
    }

    @Test void managerUsesExistingStaffAccessMatrixAndAccentedSearch() throws Exception {
        mvc.perform(get("/api/client-matches").param("name", "celine").with(user("Manager").roles("MANAGER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.matches[0].client.id").value("SYN-007"));
    }

    @Test void validNonMatchingSearchReturnsEmptyCollection() throws Exception {
        mvc.perform(get("/api/client-matches").param("name", "Zzyx").with(user("Employee").roles("EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.matches", hasSize(0)))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test void missingObituaryAttributesRemainAmbiguous() throws Exception {
        mvc.perform(get("/api/client-matches").param("name", "Lucien").with(user("Employee").roles("EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.matches[0].status").value("AMBIGUOUS"))
                .andExpect(jsonPath("$.matches[0].notice.birthYear").isEmpty())
                .andExpect(jsonPath("$.matches[0].matchingAttributes", hasSize(1)));
    }

    @Test void invalidAndMissingCriteriaNeverQueryNotices() throws Exception {
        for (String name : new String[]{"", "  ", "T", "123", "x".repeat(101)}) {
            mvc.perform(get("/api/client-matches").param("name", name).with(user("Employee").roles("EMPLOYEE")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.name").isString());
        }
        mvc.perform(get("/api/client-matches").with(user("Employee").roles("EMPLOYEE")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(notices, accounts, staffAccounts);
    }

    @Test void requestsCannotSelectAnAccountSourceOrSupplyDuplicateCriteria() throws Exception {
        for (String selector : new String[]{"source", "isSample", "clientId", "dataSource"}) {
            mvc.perform(get("/api/client-matches").param("name", "Jean").param(selector, "real")
                    .with(user("Employee").roles("EMPLOYEE"))).andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/client-matches").param("name", "Jean", "Portal")
                .with(user("Employee").roles("EMPLOYEE"))).andExpect(status().isBadRequest());
        verifyNoInteractions(notices, accounts, staffAccounts);
    }

    @Test void anonymousClientsAndUnknownRolesCannotQuery() throws Exception {
        mvc.perform(get("/api/client-matches").param("name", "Jean")).andExpect(status().isUnauthorized());
        for (String role : new String[]{"CLIENT", "OTHER"}) {
            mvc.perform(get("/api/client-matches").param("name", "Jean").with(user("Denied").roles(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(notices, accounts, staffAccounts);
    }

    @Test void portalAccountIsNeitherReturnedNorModifiedEvenWhenItsNameMatchesANotice() throws Exception {
        notices.saveAndFlush(ClientMatchingRulesTests.notice("Portal Sentinel", 1948, "Laval"));
        var before = jdbc.queryForList("SELECT * FROM client_account ORDER BY id");
        for (String name : new String[]{"Portal", "Jean", "Jean"}) {
            var body = mvc.perform(get("/api/client-matches").param("name", name).with(user("Employee").roles("EMPLOYEE")))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(body).doesNotContain("auth0|", "TEST-PRIVATE", "phoneNumber", "authSubject", "email");
            if (name.equals("Portal")) assertThat(body).contains("\"matches\":[]");
        }
        assertThat(jdbc.queryForList("SELECT * FROM client_account ORDER BY id")).isEqualTo(before);
        verifyNoInteractions(accounts, staffAccounts);
    }
}
