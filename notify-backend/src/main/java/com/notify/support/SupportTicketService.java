package com.notify.support;

import java.time.Instant;

import com.notify.client.ClientAccountRepository;
import jakarta.validation.Valid;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
public class SupportTicketService {
    private final SupportTicketRepository tickets;
    private final ClientAccountRepository clients;

    public SupportTicketService(SupportTicketRepository tickets, ClientAccountRepository clients) {
        this.tickets = tickets;
        this.clients = clients;
    }

    @Transactional
    public SupportTicketResponse submit(@Valid SupportTicketRequest request, String authenticatedSubject) {
        var client = clients.findByAuthSubject(authenticatedSubject)
                .orElseThrow(ClientAccountRequiredException::new);
        var ticket = tickets.saveAndFlush(new SupportTicket(client, request.subject().strip(),
                request.description().strip(), Instant.now()));
        return new SupportTicketResponse(ticket.getTicketNumber());
    }

    static class ClientAccountRequiredException extends RuntimeException { }
}
