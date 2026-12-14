package com.notify.signin;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** NTF-57 review fix: sign-in attempts are limited per IP address and per email. */
class SignInAttemptLimiterTests {

    private static final Instant START = Instant.parse("2026-12-14T15:00:00Z");

    private static final class MutableClock extends Clock {
        private Instant now = START;

        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }

        void advance(Duration duration) { now = now.plus(duration); }
    }

    private final MutableClock clock = new MutableClock();
    private final SignInAttemptLimiter limiter = new SignInAttemptLimiter(clock, Duration.ofMinutes(15), 3, 2);

    @Test
    void pausesAnEmailAfterTooManyWrongPasswordsUntilTheWindowEnds() {
        for (int i = 0; i < 2; i++) {
            assertThat(limiter.tryAttempt("198.51.100." + i, "Luc@Example.test")).isEmpty();
            limiter.recordFailure("Luc@Example.test");
        }

        clock.advance(Duration.ofMinutes(5));
        assertThat(limiter.tryAttempt("198.51.100.50", " luc@example.test ")).contains(Duration.ofMinutes(10));

        clock.advance(Duration.ofMinutes(10));
        assertThat(limiter.tryAttempt("198.51.100.50", "luc@example.test")).isEmpty();
    }

    @Test
    void aSuccessfulSignInClearsTheWrongPasswordCount() {
        limiter.tryAttempt("198.51.100.1", "luc@example.test");
        limiter.recordFailure("luc@example.test");
        limiter.recordSuccess("luc@example.test");
        limiter.recordFailure("luc@example.test");

        assertThat(limiter.tryAttempt("198.51.100.2", "luc@example.test")).isEmpty();
    }

    @Test
    void limitsAllAttemptsFromOneIpAddress() {
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryAttempt("203.0.113.9", "person" + i + "@example.test")).isEmpty();
        }
        assertThat(limiter.tryAttempt("203.0.113.9", "person4@example.test")).contains(Duration.ofMinutes(15));
        assertThat(limiter.tryAttempt("203.0.113.10", "person4@example.test")).isEmpty();

        clock.advance(Duration.ofMinutes(15));
        assertThat(limiter.tryAttempt("203.0.113.9", "person4@example.test")).isEmpty();
    }
}
