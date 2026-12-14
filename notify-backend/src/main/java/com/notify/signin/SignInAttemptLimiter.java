package com.notify.signin;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * NTF-57: limits sign-in attempts before they reach Auth0, so a stranger cannot use Notify's public
 * sign-in endpoint to lock people out.
 *
 * <ul>
 *   <li><b>Per IP address:</b> at most {@code per-ip} attempts (successful or not) per window. Stops
 *   one machine from spraying passwords, which would otherwise get the Notify server's IP address
 *   blocked by Auth0 for everyone.</li>
 *   <li><b>Per email:</b> at most {@code per-email-failures} wrong passwords per window. This stays below
 *   Auth0's brute-force threshold (10 by default), so Notify never sends the attempt that would make
 *   Auth0 block the account. At worst the email is paused in Notify until the window ends.</li>
 * </ul>
 *
 * Counts are kept in memory (one app instance); they reset when the app restarts.
 */
@Component
public class SignInAttemptLimiter {

    private static final int MAX_TRACKED_KEYS = 10_000;

    private final Clock clock;
    private final Duration window;
    private final int perIp;
    private final int perEmailFailures;
    private final Map<String, Counter> attemptsByIp = new ConcurrentHashMap<>();
    private final Map<String, Counter> failuresByEmail = new ConcurrentHashMap<>();

    @Autowired
    public SignInAttemptLimiter(@Value("${notify.sign-in.limit.window:15m}") Duration window,
                                @Value("${notify.sign-in.limit.per-ip:20}") int perIp,
                                @Value("${notify.sign-in.limit.per-email-failures:5}") int perEmailFailures) {
        this(Clock.systemUTC(), window, perIp, perEmailFailures);
    }

    SignInAttemptLimiter(Clock clock, Duration window, int perIp, int perEmailFailures) {
        this.clock = clock;
        this.window = window;
        this.perIp = perIp;
        this.perEmailFailures = perEmailFailures;
    }

    /**
     * Records an attempt from {@code ip} for {@code email}. Returns how long to wait when the attempt
     * must not be sent to Auth0, or empty when it may go ahead.
     */
    public Optional<Duration> tryAttempt(String ip, String email) {
        Instant now = clock.instant();
        Counter emailFailures = current(failuresByEmail, key(email), now);
        if (emailFailures != null && emailFailures.count() >= perEmailFailures) {
            return Optional.of(remaining(emailFailures, now));
        }
        Counter ipAttempts = attemptsByIp.compute(ip, (k, counter) -> increment(counter, now));
        if (ipAttempts.count() > perIp) {
            return Optional.of(remaining(ipAttempts, now));
        }
        prune(now);
        return Optional.empty();
    }

    /** Counts a wrong password for this email. */
    public void recordFailure(String email) {
        failuresByEmail.compute(key(email), (k, counter) -> increment(counter, clock.instant()));
    }

    /** A successful sign-in clears the email's wrong-password count. */
    public void recordSuccess(String email) {
        failuresByEmail.remove(key(email));
    }

    /** Tests start each case with no recorded attempts. */
    void clear() {
        attemptsByIp.clear();
        failuresByEmail.clear();
    }

    private Counter current(Map<String, Counter> counters, String key, Instant now) {
        Counter counter = counters.get(key);
        return counter == null || expired(counter, now) ? null : counter;
    }

    private Counter increment(Counter counter, Instant now) {
        return counter == null || expired(counter, now) ? new Counter(now, 1) : new Counter(counter.start(), counter.count() + 1);
    }

    private boolean expired(Counter counter, Instant now) {
        return !now.isBefore(counter.start().plus(window));
    }

    private Duration remaining(Counter counter, Instant now) {
        Duration left = Duration.between(now, counter.start().plus(window));
        return left.isNegative() ? Duration.ZERO : left;
    }

    /** Keeps memory bounded: forget windows that have ended once many keys are tracked. */
    private void prune(Instant now) {
        if (attemptsByIp.size() + failuresByEmail.size() < MAX_TRACKED_KEYS) return;
        attemptsByIp.values().removeIf(counter -> expired(counter, now));
        failuresByEmail.values().removeIf(counter -> expired(counter, now));
    }

    private static String key(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private record Counter(Instant start, int count) {
    }
}
