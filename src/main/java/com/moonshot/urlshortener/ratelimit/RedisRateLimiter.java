package com.moonshot.urlshortener.ratelimit;

import java.util.List;

import com.moonshot.urlshortener.config.AppProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Distributed token-bucket rate limiter backed by a single atomic Redis Lua
 * script (see {@code scripts/token_bucket.lua}). Atomicity in the script is what
 * makes the limiter correct when many app instances hit the same bucket.
 *
 * <p>Fail-open: if Redis is unreachable we allow the request rather than failing
 * the whole API - a deliberate availability-over-strictness trade-off.
 */
@Component
@Profile("!local")
public class RedisRateLimiter implements RateLimiter {

    private final StringRedisTemplate redis;
    @SuppressWarnings("rawtypes")
    private final RedisScript<List> script;
    private final AppProperties.Ratelimit config;

    public RedisRateLimiter(StringRedisTemplate redis, AppProperties properties) {
        this.redis = redis;
        this.config = properties.ratelimit();
        this.script = RedisScript.of(new ClassPathResource("scripts/token_bucket.lua"), List.class);
    }

    @Override
    @SuppressWarnings("rawtypes")
    public RateLimitResult tryAcquire(String clientKey) {
        long now = System.currentTimeMillis();
        long ttlMillis = Math.max(1000L, config.ttlSeconds() * 1000L);
        List result;
        try {
            result = redis.execute(script, List.of("ratelimit:" + clientKey),
                    Long.toString(config.capacity()),
                    Double.toString(config.refillPerSecond()),
                    Long.toString(now),
                    "1",
                    Long.toString(ttlMillis));
        } catch (RuntimeException ex) {
            return new RateLimitResult(true, config.capacity(), config.capacity(), 0);
        }

        if (result == null || result.size() < 2) {
            return new RateLimitResult(true, config.capacity(), config.capacity(), 0);
        }

        long allowed = ((Number) result.get(0)).longValue();
        long remaining = ((Number) result.get(1)).longValue();
        if (allowed == 1L) {
            return new RateLimitResult(true, config.capacity(), remaining, 0);
        }
        long retryAfter = (long) Math.ceil(1.0 / Math.max(config.refillPerSecond(), 0.0001));
        return new RateLimitResult(false, config.capacity(), Math.max(0, remaining), Math.max(1, retryAfter));
    }
}
