package com.notify.signin;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import com.notify.signin.SignInAttemptLimiter.Refused;
import com.notify.signin.SignInAttemptLimiter.Reservation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** NTF-57 review fixes: failed sign-ins are limited per email and IP, per IP, and (without real IPs) per email. */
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
    // 2 wrong passwords per email and IP, 4 per IP, 3 per email (only without real IPs), per 15 minutes.
    private final SignInAttemptLimiter limiter = new SignInAttemptLimiter(clock, Duration.ofMinutes(15), 2, 4, 3);

    private Reservation reserve(String ip, String email, boolean globalEmailCap) {
        var decision = limiter.reserve(ip, email, globalEmailCap);
        assertThat(decision).isInstanceOf(Reservation.class);
        return (Reservation) decision;
    }

    private void fail(String ip, String email, boolean globalEmailCap) {
        reserve(ip, email, globalEmailCap).failed();
    }

    @Test
    void attemptsAreCountedBeforeAuth0AnswersSoParallelRequestsCannotGetPast() {
        // Two requests still waiting for Auth0 already use up the per-email-and-IP limit.
        reserve("198.51.100.1", "luc@example.test", false);
        reserve("198.51.100.1", "luc@example.test", false);

        assertThat(limiter.reserve("198.51.100.1", "luc@example.test", false)).isInstanceOf(Refused.class);
    }

    @Test
    void anAttackerOnlyPausesTheirOwnAttemptsForAnEmail() {
        fail("198.51.100.66", "Luc@Example.test", false);
        fail("198.51.100.66", "luc@example.test", false);

        clock.advance(Duration.ofMinutes(5));
        assertThat(limiter.reserve("198.51.100.66", " luc@example.test ", false))
                .isEqualTo(new Refused(Duration.ofMinutes(10)));
        // The real person, from another IP address, can still sign in.
        reserve("192.0.2.10", "luc@example.test", false).succeeded();

        clock.advance(Duration.ofMinutes(10));
        reserve("198.51.100.66", "luc@example.test", false);
    }

    @Test
    void withoutRealIpsWrongPasswordsPerEmailAreCappedAcrossAllAddresses() {
        fail("198.51.100.1", "luc@example.test", true);
        fail("198.51.100.2", "luc@example.test", true);
        fail("198.51.100.3", "luc@example.test", true);

        assertThat(limiter.reserve("198.51.100.4", "luc@example.test", true)).isInstanceOf(Refused.class);
        // With real IPs (confidential application) only the per-email-and-IP limit applies.
        reserve("198.51.100.4", "luc@example.test", false);
    }

    @Test
    void successfulSignInsFromASharedOfficeIpDoNotCount() {
        for (int i = 0; i < 50; i++) {
            reserve("203.0.113.1", "person" + i + "@example.test", true).succeeded();
        }
        reserve("203.0.113.1", "person50@example.test", true);
    }

    @Test
    void oneIpAddressCannotSprayWrongPasswordsAcrossManyEmails() {
        for (int i = 0; i < 4; i++) {
            fail("203.0.113.9", "person" + i + "@example.test", false);
        }
        assertThat(limiter.reserve("203.0.113.9", "person9@example.test", false)).isInstanceOf(Refused.class);
        reserve("203.0.113.10", "person9@example.test", false);
    }

    @Test
    void aSuccessfulSignInClearsThatEmailsWrongPasswords() {
        fail("198.51.100.1", "luc@example.test", true);
        fail("198.51.100.1", "luc@example.test", true);
        reserve("192.0.2.10", "luc@example.test", true).succeeded();

        fail("198.51.100.1", "luc@example.test", true);
        reserve("198.51.100.1", "luc@example.test", true);
    }

    @Test
    void attemptsThatAreNotWrongPasswordsAreGivenBack() {
        for (int i = 0; i < 10; i++) {
            reserve("198.51.100.1", "luc@example.test", true).release();
        }
        reserve("198.51.100.1", "luc@example.test", true);
    }

    @Test
    void anEmailThatStartsLikeAnotherIsNotAffected() {
        fail("198.51.100.1", "a@example.co", true);
        fail("198.51.100.1", "a@example.co", true);
        reserve("198.51.100.2", "a@example.com", true).succeeded();

        assertThat(limiter.reserve("198.51.100.1", "a@example.co", true)).isInstanceOf(Refused.class);
    }
}
