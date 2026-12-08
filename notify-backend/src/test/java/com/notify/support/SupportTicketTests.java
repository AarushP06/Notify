package com.notify.support;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import com.notify.client.ClientAccount;
import com.notify.client.ClientAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real Flyway/PostgreSQL persistence and the actual Auth0 authority converter/security chain. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SupportTicketTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    @Autowired MockMvc mvc;
    @Autowired SupportTicketRepository tickets;
    @Autowired ClientAccountRepository clients;
    @Autowired JdbcTemplate jdbc;
    @Autowired SupportTicketService service;
    @MockitoBean JwtDecoder decoder;
    final ObjectMapper json = new ObjectMapper();
    ClientAccount client;

    @BeforeEach
    void setup() {
        tickets.deleteAll();
        clients.deleteAll();
        client = clients.saveAndFlush(new ClientAccount("auth0|ntf42-client", "Synthetic", "Client", null, Instant.now()));
        when(decoder.decode("synthetic-client-token")).thenReturn(Jwt.withTokenValue("synthetic-client-token")
                .header("alg", "RS256").subject(client.getAuthSubject()).build());
    }

    ResultActions submit(String body) throws Exception {
        return mvc.perform(post("/api/support-tickets").header("Authorization", "Bearer synthetic-client-token")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    String body(String subject, String description) {
        return json.writeValueAsString(new SupportTicketRequest(subject, description));
    }

    @Test
    void signedInClientCreatesTicketAndReceivesPersistedNumber() throws Exception {
        Instant before = Instant.now();
        String response = submit(body("Synthetic access problem", "Synthetic description"))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.ticketNumber").value(org.hamcrest.Matchers.matchesPattern("SUP-\\d{6,}")))
                .andReturn().getResponse().getContentAsString();
        assertThat(tickets.count()).isEqualTo(1);
        var stored = jdbc.queryForMap("SELECT * FROM support_ticket");
        assertThat(stored.get("ticket_number")).isEqualTo(json.readTree(response).get("ticketNumber").asString());
        var persisted = tickets.findAll().getFirst();
        assertThat(persisted.getSubject()).isEqualTo("Synthetic access problem");
        assertThat(persisted.getDescription()).isEqualTo("Synthetic description");
        assertThat(stored.get("client_account_id")).isEqualTo(client.getId());
        assertThat(persisted.getCreatedAt()).isBetween(before, Instant.now());
    }

    @Test
    void missingSubjectCreatesNothingAndIdentifiesField() throws Exception {
        submit("{\"description\":\"Synthetic description\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.subject").value("Subject is required."));
        assertThat(tickets.count()).isZero();
    }

    @ParameterizedTest @NullAndEmptySource @ValueSource(strings = {" ", "\t\n"})
    void blankSubjectsAreRejected(String subject) throws Exception {
        submit(body(subject, "Synthetic description")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.subject").exists());
        assertThat(tickets.count()).isZero();
    }

    @ParameterizedTest @NullAndEmptySource @ValueSource(strings = {" ", "\t\n"})
    void blankDescriptionsAreRejected(String description) throws Exception {
        submit(body("Synthetic subject", description)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.description").exists());
        assertThat(tickets.count()).isZero();
    }

    @Test
    void missingDescriptionAndOversizedFieldsAreRejected() throws Exception {
        submit("{\"subject\":\"Synthetic subject\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.description").exists());
        submit(body("x".repeat(201), "x".repeat(5001))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.subject").exists())
                .andExpect(jsonPath("$.fieldErrors.description").exists());
        assertThat(tickets.count()).isZero();
        submit(body("x".repeat(200), "x".repeat(5000))).andExpect(status().isCreated());
    }

    @Test
    void onlyRegisteredAuthenticatedClientsCanSubmit() throws Exception {
        mvc.perform(post("/api/support-tickets").contentType(MediaType.APPLICATION_JSON).content(body("s", "d")))
                .andExpect(status().isUnauthorized());
        for (String role : List.of("EMPLOYEE", "MANAGER")) {
            mvc.perform(post("/api/support-tickets").with(user("staff").roles(role))
                    .contentType(MediaType.APPLICATION_JSON).content(body("s", "d"))).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/support-tickets").with(user("unregistered").roles("CLIENT"))
                .contentType(MediaType.APPLICATION_JSON).content(body("s", "d")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.detail").value("A registered client account is required."));
        assertThat(tickets.count()).isZero();
    }

    @Test
    void bodyCannotOverrideOwnershipOrNumber() throws Exception {
        var other = clients.saveAndFlush(new ClientAccount("auth0|other", "Other", "Synthetic", null, Instant.now()));
        submit("""
                {"subject":"Synthetic","description":"Synthetic","clientId":%d,"client_account_id":%d,
                "authSubject":"auth0|other","role":"MANAGER","ticketNumber":"SUP-999999"}
                """.formatted(other.getId(), other.getId())).andExpect(status().isCreated());
        var ticket = tickets.findAll().getFirst();
        assertThat(ticket.getClient().getId()).isEqualTo(client.getId());
        assertThat(ticket.getTicketNumber()).isNotEqualTo("SUP-999999");
    }

    @Test
    void malformedJsonIsSanitizedAndCreatesNothing() throws Exception {
        submit("{").andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Enter a subject and description."));
        assertThat(tickets.count()).isZero();
    }

    @Test
    void simultaneousSubmissionsHaveUniqueStableNumbers() throws Exception {
        try (var executor = Executors.newFixedThreadPool(6)) {
            List<Callable<String>> tasks = new ArrayList<>();
            for (int i = 0; i < 12; i++) tasks.add(() -> service.submit(
                    new SupportTicketRequest("Concurrent synthetic", "Synthetic description"), client.getAuthSubject()).ticketNumber());
            var results = executor.invokeAll(tasks);
            List<String> numbers = new ArrayList<>();
            for (var result : results) numbers.add(result.get());
            assertThat(numbers).doesNotHaveDuplicates().allMatch(number -> number.matches("SUP-\\d{6,}"));
            assertThat(tickets.findAll()).extracting(SupportTicket::getTicketNumber).containsExactlyInAnyOrderElementsOf(numbers);
        }
    }

    @Test
    void databaseRejectsBlankFieldsAndBrokenOwnership() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO support_ticket(client_account_id,subject,description,created_at) VALUES (?, '  ', 'valid', now())", client.getId()))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO support_ticket(client_account_id,subject,description,created_at) VALUES (?, 'valid', E'\\t', now())", client.getId()))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO support_ticket(client_account_id,subject,description,created_at) VALUES (-1, 'valid', 'valid', now())"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(tickets.count()).isZero();
    }

    @Test
    void clientRouteRefreshIsServedBySpring() throws Exception {
        mvc.perform(get("/support/new")).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
    }

    @Test
    void failedDatabaseWriteNeverReturnsSuccessOrLeaksDatabaseDetails() throws Exception {
        // These objects exist only while this test runs in its isolated PostgreSQL container.
        // IDE SQL resolution against the application database cannot see this transient fixture.
        jdbc.execute("CREATE FUNCTION ntf42_refuse_insert() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'private database detail'; END; $$");
        jdbc.execute("CREATE TRIGGER ntf42_refuse_insert BEFORE INSERT ON support_ticket FOR EACH ROW EXECUTE FUNCTION ntf42_refuse_insert()");
        try {
            submit(body("Synthetic subject", "Synthetic description"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.detail").value("The ticket could not be submitted. Please try again later."))
                    .andExpect(jsonPath("$.ticketNumber").doesNotExist());
            assertThat(tickets.count()).isZero();
        } finally {
            jdbc.execute("DROP TRIGGER ntf42_refuse_insert ON support_ticket");
            jdbc.execute("DROP FUNCTION ntf42_refuse_insert()");
        }
    }
}
