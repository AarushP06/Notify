package com.notify.support;

import java.time.Clock;
import java.util.EnumSet;
import java.util.List;

import com.notify.account.UserAccount;
import com.notify.account.UserAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** NTF-43: managers review, answer and close support tickets. */
@Service
public class SupportInboxService {

    private final SupportTicketRepository tickets;
    private final SupportTicketReplyRepository replies;
    private final UserAccountRepository accounts;
    private final Clock clock;

    public SupportInboxService(SupportTicketRepository tickets, SupportTicketReplyRepository replies,
                               UserAccountRepository accounts, Clock clock) {
        this.tickets = tickets;
        this.replies = replies;
        this.accounts = accounts;
        this.clock = clock;
    }

    /** The open list (open and answered tickets), or the closed tickets. */
    @Transactional(readOnly = true)
    public List<SupportTicketViews.ManagerSummary> list(boolean closed) {
        var statuses = closed ? EnumSet.of(SupportTicketStatus.CLOSED)
                : EnumSet.of(SupportTicketStatus.OPEN, SupportTicketStatus.ANSWERED);
        return tickets.findTop500ByStatusInOrderByLastActivityAtDescIdDesc(statuses).stream()
                .map(SupportTicketViews.ManagerSummary::from).toList();
    }

    @Transactional(readOnly = true)
    public SupportTicketViews.Details find(long id) {
        var ticket = tickets.findDetails(id).orElseThrow(SupportTicketNotFoundException::new);
        return SupportTicketViews.Details.forManager(ticket, replies.findByTicket_IdOrderByCreatedAtAscIdAsc(id));
    }

    /** Adds the reply to the ticket and notifies the client (shown in their portal until they open it). */
    @Transactional
    public SupportTicketViews.Details reply(long id, String message, String managerSubject) {
        var ticket = tickets.findForUpdate(id).orElseThrow(SupportTicketNotFoundException::new);
        var now = clock.instant();
        ticket.answer(now);
        replies.save(new SupportTicketReply(ticket, message.strip(), managerSubject, authorName(managerSubject), now));
        return find(id);
    }

    @Transactional
    public SupportTicketViews.Details close(long id, String managerSubject) {
        var ticket = tickets.findForUpdate(id).orElseThrow(SupportTicketNotFoundException::new);
        ticket.close(managerSubject, clock.instant());
        return find(id);
    }

    /** The manager's name from their account; the dev user's configured name is used as is. */
    private String authorName(String subject) {
        return accounts.findByAuthSubject(subject).map(UserAccount::getFullName)
                .filter(name -> !name.isBlank())
                .orElse(subject.contains("|") ? "Notify manager" : subject);
    }
}
