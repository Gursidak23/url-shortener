package com.moonshot.urlshortener.ratelimit;

import java.util.concurrent.ConcurrentHashMap;

import com.moonshot.urlshortener.config.AppProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * In-process token-bucket limiter used by the {@code local} profile so rate
 * limiting works without Redis. It mirrors the semantics of the Redis + Lua
 * limiter (capacity + steady refill) but is per-instance only, which is exactly
 * what a single-node local run needs.
 *
 * <p>Idle buckets are pruned so the map cannot grow without bound: every client
 * key (one per IP or API key) would otherwise be retained for the lifetime of the
 * process. This mirrors the {@code PEXPIRE} the Redis limiter applies to its
 * bucket keys.
 */
@Component
@Profile("local")
public class InMemoryRateLimiter implements RateLimiter {

    /** Prune only once the map is big enough for the scan to be worth it. */
    private static final int PRUNE_THRESHOLD = 1024;

    private final AppProperties.Ratelimit config;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public InMemoryRateLimiter(AppProperties properties) {
        this.config = properties.ratelimit();
    }

    @Override
    public RateLimitResult tryAcquire(String clientKey) {
        long capacity = config.capacity();
        double refillPerSecond = config.refillPerSecond();
        Bucket bucket = buckets.computeIfAbsent(clientKey, k -> new Bucket(capacity, System.nanoTime()));

        RateLimitResult result;
        synchronized (bucket) {
            long now = System.nanoTime();
            double elapsedSeconds = (now - bucket.lastRefillNanos) / 1_000_000_000.0;
            bucket.tokens = Math.min(capacity, bucket.tokens + elapsedSeconds * refillPerSecond);
            bucket.lastRefillNanos = now;

            if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0;
                result = new RateLimitResult(true, capacity, (long) Math.floor(bucket.tokens), 0);
            } else {
                long retryAfter = (long) Math.ceil(1.0 / Math.max(refillPerSecond, 0.0001));
                result = new RateLimitResult(false, capacity, 0, Math.max(1, retryAfter));
            }
        }

        pruneIdleBuckets();
        return result;
    }

    /**
     * Drops buckets untouched for longer than the configured TTL. A bucket idle
     * that long has refilled to capacity anyway, so recreating it on the next
     * request is equivalent to keeping it.
     */
    private void pruneIdleBuckets() {
        if (buckets.size() <= PRUNE_THRESHOLD) {
            return;
        }
        long cutoffNanos = System.nanoTime() - Math.max(1L, config.ttlSeconds()) * 1_000_000_000L;
        buckets.values().removeIf(b -> {
            synchronized (b) {
                return b.lastRefillNanos < cutoffNanos;
            }
        });
    }

    /** Visible for tests: number of buckets currently retained. */
    int trackedBuckets() {
        return buckets.size();
    }

    private static final class Bucket {
        private double tokens;
        private long lastRefillNanos;

        private Bucket(double tokens, long lastRefillNanos) {
            this.tokens = tokens;
            this.lastRefillNanos = lastRefillNanos;
        }
    }
}
