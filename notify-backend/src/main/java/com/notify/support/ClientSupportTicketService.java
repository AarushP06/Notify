package com.notify.support;

import com.notify.client.ClientAccount;
import com.notify.client.ClientAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** NTF-43: a client sees their own tickets and the replies; opening a ticket clears its notification. */
@Service
public class ClientSupportTicketService {

    private final SupportTicketRepository tickets;
    private final SupportTicketReplyRepository replies;
    private final ClientAccountRepository clients;

    public ClientSupportTicketService(SupportTicketRepository tickets, SupportTicketReplyRepository replies,
                                      ClientAccountRepository clients) {
        this.tickets = tickets;
        this.replies = replies;
        this.clients = clients;
    }

    @Transactional(readOnly = true)
    public SupportTicketViews.ClientTickets list(String clientSubject) {
        var own = tickets.findByClient_IdOrderByLastActivityAtDescIdDesc(client(clientSubject).getId());
        return new SupportTicketViews.ClientTickets(own.stream().filter(SupportTicket::isClientUnread).count(),
                own.stream().map(SupportTicketViews.ClientSummary::from).toList());
    }

    @Transactional
    public SupportTicketViews.Details open(long id, String clientSubject) {
        var ticket = tickets.findByIdAndClient_Id(id, client(clientSubject).getId())
                .orElseThrow(SupportTicketNotFoundException::new);
        ticket.markSeenByClient();
        return SupportTicketViews.Details.forClient(ticket, replies.findByTicket_IdOrderByCreatedAtAscIdAsc(id));
    }

    private ClientAccount client(String subject) {
        return clients.findByAuthSubject(subject)
                .orElseThrow(SupportTicketService.ClientAccountRequiredException::new);
    }
}
