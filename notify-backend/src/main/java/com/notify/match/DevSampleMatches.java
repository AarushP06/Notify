package com.notify.match;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import com.notify.notice.ObituaryNotice;
import com.notify.notice.ObituaryNoticeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Fictional policy records and candidate matches; never runs outside dev. */
@Component
@Profile("dev")
@Order(2)
class DevSampleMatches implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DevSampleMatches.class);
    private static final String SOURCE = "https://example.com/notify-dev/notices/";
    private final ClientRecordRepository clients;
    private final CandidateMatchRepository matches;
    private final ObituaryNoticeRepository notices;
    private final Clock clock;

    DevSampleMatches(ClientRecordRepository clients, CandidateMatchRepository matches,
                     ObituaryNoticeRepository notices, Clock clock) {
        this.clients = clients;
        this.matches = matches;
        this.notices = notices;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (clients.count() != 0 || matches.count() != 0) return;
        var jean = notices.findBySourceUrl(SOURCE + "1");
        var chantal = notices.findBySourceUrl(SOURCE + "2");
        var lucien = notices.findBySourceUrl(SOURCE + "10");
        if (jean.isEmpty() || chantal.isEmpty() || lucien.isEmpty()) return;

        var reviewClient = client("00000000-0000-0000-0000-000000004601", "L-48213",
                "Jean Tremblay", "1948-03-12", "Laval", "Louise Tremblay", ClientRecord.PolicyStatus.ACTIVE);
        var strongClient = client("00000000-0000-0000-0000-000000004602", "L-48214",
                "Chantal Tremblay", "1955-05-08", "Québec", "Robert Roy", ClientRecord.PolicyStatus.ACTIVE);
        var weakClient = client("00000000-0000-0000-0000-000000004603", "L-48215",
                "Lucien Gagnon", "1944-06-02", "Montréal", null, ClientRecord.PolicyStatus.LAPSED);
        clients.saveAll(List.of(reviewClient, strongClient, weakClient));
        matches.saveAll(List.of(match("00000000-0000-0000-0000-000000004611", 1042, jean.get(), reviewClient, 94),
                match("00000000-0000-0000-0000-000000004612", 1043, chantal.get(), strongClient, 96),
                match("00000000-0000-0000-0000-000000004613", 1044, lucien.get(), weakClient, 41)));
        log.warn("DEV SAMPLE MATCHES loaded (3 fictional policy clients and candidate matches) – local development only");
    }

    private ClientRecord client(String id, String policy, String name, String born, String city,
                                String spouse, ClientRecord.PolicyStatus status) {
        return new ClientRecord(UUID.fromString(id), policy, name, LocalDate.parse(born), city, spouse, status, null);
    }

    private CandidateMatch match(String id, long caseNumber, ObituaryNotice notice, ClientRecord client, int score) {
        return new CandidateMatch(UUID.fromString(id), caseNumber, notice, client, score, null, clock.instant());
    }
}
