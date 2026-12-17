package com.notify.support;

import java.time.Instant;

import com.notify.client.ClientAccount;
import com.notify.client.ClientAccountRepository;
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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** NTF-43 acceptance criteria against a real PostgreSQL database. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SupportInboxTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static final RequestPostProcessor MANAGER = user("Morgan Manager").roles("MANAGER");
    private static final RequestPostProcessor EMPLOYEE = user("Avery Employee").roles("EMPLOYEE");
    private static final RequestPostProcessor CLIENT = user("auth0|ntf43-client").roles("CLIENT");
    private static final RequestPostProcessor OTHER_CLIENT = user("auth0|ntf43-other").roles("CLIENT");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SupportTicketRepository tickets;

    @Autowired
    private SupportTicketReplyRepository replies;

    @Autowired
    private ClientAccountRepository clients;

    // Required by the API security configuration (Auth0 tokens); these tests sign in directly.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private ClientAccount client;

    @BeforeEach
    void oneOpenTicket() {
        replies.deleteAll();
        tickets.deleteAll();
        clients.deleteAll();
        client = clients.save(new ClientAccount("auth0|ntf43-client", "Sylvie", "Lapointe", null, Instant.now()));
        clients.save(new ClientAccount("auth0|ntf43-other", "Other", "Client", null, Instant.now()));
    }

    private long submit(String subject) {
        return tickets.saveAndFlush(new SupportTicket(client, subject, "Synthetic description.", Instant.now())).getId();
    }

    private ResultActions reply(RequestPostProcessor as, long id, String message) throws Exception {
        return mockMvc.perform(post("/api/support-tickets/{id}/replies", id).with(as)
                .contentType(MediaType.APPLICATION_JSON).content("{\"message\": \"" + message + "\"}"));
    }

    private ResultActions close(RequestPostProcessor as, long id) throws Exception {
        return mockMvc.perform(post("/api/support-tickets/{id}/close", id).with(as));
    }

    @Test
    void managerSeesOpenTicketsWithTheClientAndStatus() throws Exception {
        long id = submit("Cannot find a notice");

        mockMvc.perform(get("/api/support-tickets").with(MANAGER))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].ticketNumber").value(org.hamcrest.Matchers.matchesPattern("SUP-\\d{6,}")))
                .andExpect(jsonPath("$[0].subject").value("Cannot find a notice"))
                .andExpect(jsonPath("$[0].clientName").value("Sylvie Lapointe"))
                .andExpect(jsonPath("$[0].status").value("OPEN"));
        mockMvc.perform(get("/api/support-tickets/{id}", id).with(MANAGER))
                .andExpect(jsonPath("$.description").value("Synthetic description."))
                .andExpect(jsonPath("$.replies", hasSize(0)));
    }

    // Scenario 1: Answer a ticket

    @Test
    void theReplyIsShownOnTheTicketAndTheClientIsNotified() throws Exception {
        long id = submit("Cannot find a notice");

        reply(MANAGER, id, "  We are looking into it.  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.replies", hasSize(1)))
                .andExpect(jsonPath("$.replies[0].message").value("We are looking into it."))
                .andExpect(jsonPath("$.replies[0].authorName").value("Morgan Manager"));

        // The client is notified: the ticket is marked unread in their portal...
        mockMvc.perform(get("/api/clients/me/support-tickets").with(CLIENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1))
                .andExpect(jsonPath("$.tickets[0].unread").value(true))
                .andExpect(jsonPath("$.tickets[0].status").value("ANSWERED"));
        // ...sees the reply from the support team when they open it, and the notification is cleared.
        mockMvc.perform(get("/api/clients/me/support-tickets/{id}", id).with(CLIENT))
                .andExpect(jsonPath("$.replies[0].message").value("We are looking into it."))
                .andExpect(jsonPath("$.replies[0].authorName").value("Notify support"));
        mockMvc.perform(get("/api/clients/me/support-tickets").with(CLIENT))
                .andExpect(jsonPath("$.unreadCount").value(0))
                .andExpect(jsonPath("$.tickets[0].unread").value(false));
    }

    @Test
    void anEmptyOrTooLongReplyIsRefusedAndNothingChanges() throws Exception {
        long id = submit("Cannot find a notice");

        reply(MANAGER, id, "   ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.message").value("Write a reply before sending it."));
        reply(MANAGER, id, "x".repeat(5001)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.message").isNotEmpty());

        assertThat(replies.count()).isZero();
        assertThat(tickets.findById(id)).get().extracting(SupportTicket::getStatus).isEqualTo(SupportTicketStatus.OPEN);
    }

    // Scenario 2: Close a ticket

    @Test
    void anAnsweredTicketIsClosedAndLeavesTheOpenList() throws Exception {
        long id = submit("Cannot find a notice");
        reply(MANAGER, id, "Found it, here is the link.").andExpect(status().isCreated());

        close(MANAGER, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedAt").isNotEmpty());

        mockMvc.perform(get("/api/support-tickets").with(MANAGER)).andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get("/api/support-tickets").param("view", "closed").with(MANAGER))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].status").value("CLOSED"));
        // The client sees the ticket as closed.
        mockMvc.perform(get("/api/clients/me/support-tickets").with(CLIENT))
                .andExpect(jsonPath("$.tickets[0].status").value("CLOSED"));
    }

    @Test
    void aTicketMustBeAnsweredBeforeItIsClosed() throws Exception {
        long id = submit("Cannot find a notice");

        close(MANAGER, id)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Reply to the client before closing this ticket."));
        assertThat(tickets.findById(id)).get().extracting(SupportTicket::getStatus).isEqualTo(SupportTicketStatus.OPEN);
    }

    @Test
    void aClosedTicketCannotBeAnsweredOrClosedAgain() throws Exception {
        long id = submit("Cannot find a notice");
        reply(MANAGER, id, "Done.").andExpect(status().isCreated());
        close(MANAGER, id).andExpect(status().isOk());

        reply(MANAGER, id, "One more thing").andExpect(status().isConflict());
        close(MANAGER, id).andExpect(status().isConflict());
        assertThat(replies.count()).isEqualTo(1);
    }

    @Test
    void unknownTicketsAreNotFound() throws Exception {
        mockMvc.perform(get("/api/support-tickets/{id}", 999_999).with(MANAGER)).andExpect(status().isNotFound());
        reply(MANAGER, 999_999, "Hello").andExpect(status().isNotFound());
    }

    // Access

    @Test
    void onlyManagersReviewAnswerAndCloseTickets() throws Exception {
        long id = submit("Cannot find a notice");

        mockMvc.perform(get("/api/support-tickets")).andExpect(status().isUnauthorized());
        for (RequestPostProcessor notManager : new RequestPostProcessor[] {EMPLOYEE, CLIENT}) {
            mockMvc.perform(get("/api/support-tickets").with(notManager)).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/support-tickets/{id}", id).with(notManager)).andExpect(status().isForbidden());
            reply(notManager, id, "Hello").andExpect(status().isForbidden());
            close(notManager, id).andExpect(status().isForbidden());
        }
        assertThat(replies.count()).isZero();
    }

    @Test
    void aClientOnlySeesTheirOwnTickets() throws Exception {
        long id = submit("Cannot find a notice");

        mockMvc.perform(get("/api/clients/me/support-tickets").with(OTHER_CLIENT))
                .andExpect(jsonPath("$.tickets", hasSize(0)));
        mockMvc.perform(get("/api/clients/me/support-tickets/{id}", id).with(OTHER_CLIENT))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/clients/me/support-tickets").with(MANAGER)).andExpect(status().isForbidden());
    }
}
