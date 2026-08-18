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
 */
@Component
@Profile("local")
public class InMemoryRateLimiter implements RateLimiter {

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

        synchronized (bucket) {
            long now = System.nanoTime();
            double elapsedSeconds = (now - bucket.lastRefillNanos) / 1_000_000_000.0;
            bucket.tokens = Math.min(capacity, bucket.tokens + elapsedSeconds * refillPerSecond);
            bucket.lastRefillNanos = now;

            if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0;
                return new RateLimitResult(true, capacity, (long) Math.floor(bucket.tokens), 0);
            }
            long retryAfter = (long) Math.ceil(1.0 / Math.max(refillPerSecond, 0.0001));
            return new RateLimitResult(false, capacity, 0, Math.max(1, retryAfter));
        }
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
