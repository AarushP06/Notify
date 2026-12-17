package com.notify.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import com.notify.client.ClientAccount;
import com.notify.client.ClientAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-43, dev profile only: a fictional client with an open, an answered and a closed ticket, so the
 * manager's Support pages can be tried locally. Never real people or real client data.
 */
@Component
@Profile("dev")
class DevSampleSupportTickets implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevSampleSupportTickets.class);
    static final String SAMPLE_CLIENT = "dev|ntf43-sample-client";

    private final SupportTicketRepository tickets;
    private final SupportTicketReplyRepository replies;
    private final ClientAccountRepository clients;
    private final Clock clock;

    DevSampleSupportTickets(SupportTicketRepository tickets, SupportTicketReplyRepository replies,
                            ClientAccountRepository clients, Clock clock) {
        this.tickets = tickets;
        this.replies = replies;
        this.clients = clients;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (tickets.count() > 0) {
            return;
        }
        Instant now = clock.instant();
        ClientAccount client = clients.findByAuthSubject(SAMPLE_CLIENT).orElseGet(() -> clients.save(
                new ClientAccount(SAMPLE_CLIENT, "Sylvie", "Lapointe", null, now.minus(Duration.ofDays(30)))));

        tickets.save(new SupportTicket(client, "I can't find my father's notice",
                "My father passed away last week in Longueuil, but I can't find his notice when I search "
                        + "his name. Is it possible it hasn't been collected yet?", now.minus(Duration.ofHours(3))));

        var answered = tickets.save(new SupportTicket(client, "How do I update my phone number?",
                "I changed my phone number. Where can I update it in my account?", now.minus(Duration.ofDays(2))));
        Instant answeredAt = now.minus(Duration.ofDays(1));
        answered.answer(answeredAt);
        replies.save(new SupportTicketReply(answered, "Hello Sylvie, you can update it from your account page. "
                + "Let us know if anything doesn't work.", "dev|ntf43-sample-manager", "Luc Bergeron", answeredAt));

        var closed = tickets.save(new SupportTicket(client, "Thank you",
                "Thank you for your help with my mother's notice.", now.minus(Duration.ofDays(6))));
        Instant repliedAt = now.minus(Duration.ofDays(5));
        closed.answer(repliedAt);
        replies.save(new SupportTicketReply(closed, "You're welcome, and our condolences.",
                "dev|ntf43-sample-manager", "Luc Bergeron", repliedAt));
        closed.close("dev|ntf43-sample-manager", now.minus(Duration.ofDays(4)));

        log.warn("DEV SAMPLE SUPPORT TICKETS loaded (3 fictional tickets) – local development only");
    }
}
