package com.notify.support;

import java.time.Instant;
import java.util.List;

/** NTF-43: what managers and clients see of support tickets. */
public final class SupportTicketViews {

    /** What clients see as the author of every reply. */
    static final String SUPPORT_TEAM = "Notify support";

    private SupportTicketViews() { }

    /** One row of the manager's list. */
    public record ManagerSummary(long id, String ticketNumber, String subject, String clientName,
                                 SupportTicketStatus status, Instant createdAt, Instant lastActivityAt) {
        static ManagerSummary from(SupportTicket ticket) {
            return new ManagerSummary(ticket.getId(), ticket.getTicketNumber(), ticket.getSubject(),
                    nameOf(ticket), ticket.getStatus(), ticket.getCreatedAt(), ticket.getLastActivityAt());
        }
    }

    public record Reply(long id, String message, String authorName, Instant createdAt) {
    }

    /** A whole ticket: the client's message and every reply, oldest first. */
    public record Details(long id, String ticketNumber, String subject, String description, String clientName,
                          SupportTicketStatus status, Instant createdAt, Instant closedAt, List<Reply> replies) {
        static Details forManager(SupportTicket ticket, List<SupportTicketReply> replies) {
            return new Details(ticket.getId(), ticket.getTicketNumber(), ticket.getSubject(), ticket.getDescription(),
                    nameOf(ticket), ticket.getStatus(), ticket.getCreatedAt(), ticket.getClosedAt(),
                    replies.stream().map(reply -> new Reply(reply.getId(), reply.getMessage(), reply.getAuthorName(),
                            reply.getCreatedAt())).toList());
        }

        /** Clients see replies from the support team, not the manager's name. */
        static Details forClient(SupportTicket ticket, List<SupportTicketReply> replies) {
            return new Details(ticket.getId(), ticket.getTicketNumber(), ticket.getSubject(), ticket.getDescription(),
                    nameOf(ticket), ticket.getStatus(), ticket.getCreatedAt(), ticket.getClosedAt(),
                    replies.stream().map(reply -> new Reply(reply.getId(), reply.getMessage(), SUPPORT_TEAM,
                            reply.getCreatedAt())).toList());
        }
    }

    /** One row of the client's own list; {@code unread} is the notification of a new reply or closing. */
    public record ClientSummary(long id, String ticketNumber, String subject, SupportTicketStatus status,
                                Instant createdAt, Instant lastActivityAt, boolean unread) {
        static ClientSummary from(SupportTicket ticket) {
            return new ClientSummary(ticket.getId(), ticket.getTicketNumber(), ticket.getSubject(), ticket.getStatus(),
                    ticket.getCreatedAt(), ticket.getLastActivityAt(), ticket.isClientUnread());
        }
    }

    public record ClientTickets(long unreadCount, List<ClientSummary> tickets) {
    }

    static String nameOf(SupportTicket ticket) {
        var client = ticket.getClient();
        return (client.getFirstName() + " " + client.getLastName()).strip();
    }
}
