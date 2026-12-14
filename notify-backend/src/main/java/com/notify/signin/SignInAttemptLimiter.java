package com.notify.signin;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * NTF-57: limits failed sign-ins before they reach Auth0, so Notify's public sign-in endpoint cannot be
 * used to lock people out.
 *
 * <p>Every attempt is counted as a possible failure <b>as soon as it starts</b> ({@link #reserve}), so
 * requests sent at the same time cannot get past a limit while Auth0 is still answering. The attempt is
 * given back when it turns out not to be a wrong password ({@link Reservation#succeeded()} or
 * {@link Reservation#release()}).
 *
 * <ul>
 *   <li><b>Per email and IP address:</b> at most {@code per-email-per-ip-failures} wrong passwords. An
 *   attacker only pauses their own attempts for that email, never the real person's.</li>
 *   <li><b>Per IP address:</b> at most {@code per-ip-failures} wrong passwords, whatever the email, so one
 *   machine cannot spray passwords. Successful sign-ins do not count, so an office behind one public
 *   IP can sign in normally.</li>
 *   <li><b>Per email, only without the person's real IP</b> ({@code globalEmailCap}): when Auth0 sees
 *   every attempt as coming from the Notify server (no confidential application), at most
 *   {@code per-email-failures} wrong passwords reach Auth0 for an email in all. This stays below Auth0's
 *   brute-force threshold (10), so Auth0 never blocks the account everywhere. The cost is that anyone
 *   can pause sign-in for that email in Notify until the window ends, which is why deployments should
 *   configure the confidential application (see docs/authentication.md).</li>
 * </ul>
 *
 * Counts are kept in memory (one app instance) and reset when the app restarts.
 */
@Component
public class SignInAttemptLimiter {

    private static final int MAX_TRACKED_KEYS = 10_000;

    private final Clock clock;
    private final Duration window;
    private final int perEmailPerIpFailures;
    private final int perIpFailures;
    private final int perEmailFailures;
    private final Map<String, Counter> counters = new HashMap<>();

    @Autowired
    public SignInAttemptLimiter(@Value("${notify.sign-in.limit.window:15m}") Duration window,
                                @Value("${notify.sign-in.limit.per-email-per-ip-failures:5}") int perEmailPerIpFailures,
                                @Value("${notify.sign-in.limit.per-ip-failures:20}") int perIpFailures,
                                @Value("${notify.sign-in.limit.per-email-failures:5}") int perEmailFailures) {
        this(Clock.systemUTC(), window, perEmailPerIpFailures, perIpFailures, perEmailFailures);
    }

    SignInAttemptLimiter(Clock clock, Duration window, int perEmailPerIpFailures, int perIpFailures,
                         int perEmailFailures) {
        this.clock = clock;
        this.window = window;
        this.perEmailPerIpFailures = perEmailPerIpFailures;
        this.perIpFailures = perIpFailures;
        this.perEmailFailures = perEmailFailures;
    }

    /** The result of {@link #reserve}: either a reservation to settle, or how long to wait. */
    public sealed interface Decision permits Reservation, Refused {
    }

    /** The attempt is refused; try again after {@code retryAfter}. */
    public record Refused(Duration retryAfter) implements Decision {
    }

    /** The attempt may go to Auth0. Settle it once Auth0 answers. */
    public final class Reservation implements Decision {
        private final List<String> keys;
        private final String emailKey;
        private final Instant reservedAt;
        private boolean settled;

        private Reservation(List<String> keys, String emailKey, Instant reservedAt) {
            this.keys = keys;
            this.emailKey = emailKey;
            this.reservedAt = reservedAt;
        }

        /** Wrong password: the attempt stays counted. */
        public void failed() {
            synchronized (SignInAttemptLimiter.this) {
                settled = true;
            }
        }

        /** Signed in: give the attempt back and forget this email's earlier wrong passwords. */
        public void succeeded() {
            synchronized (SignInAttemptLimiter.this) {
                if (settled) return;
                settled = true;
                // Auth0 also resets its own count after a successful sign-in.
                counters.keySet().removeIf(this::isThisEmail);
                for (String key : keys) {
                    if (!isThisEmail(key)) giveBack(key);
                }
            }
        }

        /** Not a wrong password (Auth0 down, blocked account…): give the attempt back. */
        public void release() {
            synchronized (SignInAttemptLimiter.this) {
                if (settled) return;
                settled = true;
                keys.forEach(this::giveBack);
            }
        }

        private boolean isThisEmail(String key) {
            return key.equals(emailKey) || key.startsWith(emailKey + "|");
        }

        private void giveBack(String key) {
            Counter counter = counters.get(key);
            if (counter != null && !counter.start().isAfter(reservedAt) && !expired(counter, clock.instant())) {
                counters.put(key, new Counter(counter.start(), Math.max(0, counter.count() - 1)));
            }
        }
    }

    /**
     * Counts an attempt from {@code ip} for {@code email} before it is sent to Auth0. Returns a
     * {@link Refused} when a limit is reached (nothing is counted), otherwise a {@link Reservation}.
     *
     * @param globalEmailCap true when Auth0 cannot see the person's real IP, so wrong passwords for an
     *                       email must also be capped across all IP addresses.
     */
    public synchronized Decision reserve(String ip, String email, boolean globalEmailCap) {
        Instant now = clock.instant();
        String emailKey = "email:" + normalize(email);
        List<String> keys = new ArrayList<>(List.of(emailKey + "|ip:" + ip, "ip:" + ip));
        List<Integer> limits = new ArrayList<>(List.of(perEmailPerIpFailures, perIpFailures));
        if (globalEmailCap) {
            keys.add(emailKey);
            limits.add(perEmailFailures);
        }

        Duration wait = Duration.ZERO;
        for (int i = 0; i < keys.size(); i++) {
            Counter counter = live(keys.get(i), now);
            if (counter != null && counter.count() >= limits.get(i)) {
                Duration left = Duration.between(now, counter.start().plus(window));
                if (left.compareTo(wait) > 0) wait = left;
            }
        }
        if (!wait.isZero()) return new Refused(wait);

        for (String key : keys) {
            Counter counter = live(key, now);
            counters.put(key, counter == null ? new Counter(now, 1) : new Counter(counter.start(), counter.count() + 1));
        }
        prune(now);
        return new Reservation(List.copyOf(keys), emailKey, now);
    }

    /** Tests start each case with no recorded attempts. */
    synchronized void clear() {
        counters.clear();
    }

    private Counter live(String key, Instant now) {
        Counter counter = counters.get(key);
        return counter == null || expired(counter, now) ? null : counter;
    }

    private boolean expired(Counter counter, Instant now) {
        return !now.isBefore(counter.start().plus(window));
    }

    /** Keeps memory bounded: forget windows that have ended once many keys are tracked. */
    private void prune(Instant now) {
        if (counters.size() < MAX_TRACKED_KEYS) return;
        counters.values().removeIf(counter -> expired(counter, now));
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private record Counter(Instant start, int count) {
    }
}
