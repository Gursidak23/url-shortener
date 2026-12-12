package com.moonshot.urlshortener.security;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

/**
 * Slows password guessing and mass sign-ups, which the general API rate limit
 * (tens of requests a second) is far too generous for.
 *
 * <ul>
 *   <li>Sign-in: 10 failures in 15 minutes for one username from one address, or
 *       50 from one address in total, and that address must wait out the window.
 *       Counting per address (not per username alone) means a stranger can't lock
 *       someone out of their account. A successful sign-in clears the pair.</li>
 *   <li>Sign-up: {@code app.accounts.signups-per-hour} new accounts per address.</li>
 * </ul>
 *
 * <p>Counts are kept in memory, per instance. That is enough for a single
 * instance; several instances would each allow the full budget.
 */
@Component
public class AuthThrottle {

    static final int MAX_FAILURES_PER_ACCOUNT = 10;
    static final int MAX_FAILURES_PER_ADDRESS = 50;

    private final int maxSignups;

    private final Cache<String, AtomicInteger> failures = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(15))
            .maximumSize(50_000)
            .build();

    private final Cache<String, AtomicInteger> signups = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(1))
            .maximumSize(50_000)
            .build();

    public AuthThrottle(AccountProperties properties) {
        this.maxSignups = Math.max(1, properties.signupsPerHour());
    }

    public boolean loginBlocked(String ip, String username) {
        return count(failures, pair(ip, username)) >= MAX_FAILURES_PER_ACCOUNT
                || count(failures, "ip:" + ip) >= MAX_FAILURES_PER_ADDRESS;
    }

    public void loginFailed(String ip, String username) {
        increment(failures, pair(ip, username));
        increment(failures, "ip:" + ip);
    }

    public void loginSucceeded(String ip, String username) {
        failures.invalidate(pair(ip, username));
    }

    public boolean signupBlocked(String ip) {
        return count(signups, ip) >= maxSignups;
    }

    private static String pair(String ip, String username) {
        return "pair:" + ip + "|" + username;
    }

    public void signedUp(String ip) {
        increment(signups, ip);
    }

    private static int count(Cache<String, AtomicInteger> cache, String key) {
        AtomicInteger value = cache.getIfPresent(key);
        return value == null ? 0 : value.get();
    }

    private static void increment(Cache<String, AtomicInteger> cache, String key) {
        cache.get(key, k -> new AtomicInteger()).incrementAndGet();
    }
}
