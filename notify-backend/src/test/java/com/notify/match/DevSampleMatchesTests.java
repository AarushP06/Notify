package com.notify.match;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("dev")
@Testcontainers
class DevSampleMatchesTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired ClientRecordRepository clients;
    @Autowired CandidateMatchRepository matches;
    @Autowired MatchService service;

    @Test
    void devProfileLoadsStrongReviewAndWeakFictionalMatches() {
        assertThat(clients.count()).isEqualTo(3);
        assertThat(matches.count()).isEqualTo(3);

        var review = service.find(UUID.fromString("00000000-0000-0000-0000-000000004611"));
        assertThat(review.strength()).isEqualTo(MatchStrength.STRONG);
        assertThat(review.comparedFields().get(3).result())
                .isEqualTo(MatchComparisonService.Result.NEEDS_REVIEW);
        var strong = service.find(UUID.fromString("00000000-0000-0000-0000-000000004612"));
        assertThat(strong.strength()).isEqualTo(MatchStrength.STRONG);
        assertThat(strong.comparedFields().get(3).result()).isEqualTo(MatchComparisonService.Result.AGREES);
        var weak = service.find(UUID.fromString("00000000-0000-0000-0000-000000004613"));
        assertThat(weak.strength()).isEqualTo(MatchStrength.WEAK);
        assertThat(weak.comparedFields().get(1).result())
                .isEqualTo(MatchComparisonService.Result.NO_INFORMATION);
    }
}
