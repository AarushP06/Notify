package com.notify.investigation;

import java.time.Clock;
import java.util.UUID;

import com.notify.match.CandidateMatchRepository;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-40: one fictional evidence item on NTF-46's dev case 1043, until NTF-47 lets employees add
 * evidence. Only with the dev profile, after the NTF-46 sample cases, and only into an empty table.
 * Case 1043 can then be closed as death confirmed (Scenario 1); cases 1042 and 1044 have no evidence
 * and are refused (Scenario 2). Open them at /investigations/{case ID}.
 */
@Component
@Profile("dev")
@Order(3)
class DevSampleInvestigations implements ApplicationRunner {

    /** NTF-46's dev case 1043 (agreeing fields). */
    static final UUID WITH_EVIDENCE = UUID.fromString("00000000-0000-0000-0000-000000004612");

    private static final Logger log = LoggerFactory.getLogger(DevSampleInvestigations.class);

    private final CandidateMatchRepository matches;
    private final EvidenceCheckRepository evidence;
    private final Clock clock;

    DevSampleInvestigations(CandidateMatchRepository matches, EvidenceCheckRepository evidence, Clock clock) {
        this.matches = matches;
        this.evidence = evidence;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(@NonNull ApplicationArguments args) {
        if (evidence.count() > 0 || !matches.existsById(WITH_EVIDENCE)) {
            return;
        }
        evidence.save(new EvidenceCheck(WITH_EVIDENCE, EvidenceCheck.Kind.LINK,
                "https://example.com/notify-dev/notices/2", "Development User", clock.instant()));
        log.warn("DEV SAMPLE EVIDENCE loaded on case 1043: /investigations/{} – local development only", WITH_EVIDENCE);
    }
}
