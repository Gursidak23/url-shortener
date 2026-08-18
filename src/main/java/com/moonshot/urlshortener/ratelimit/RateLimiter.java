package com.moonshot.urlshortener.ratelimit;

/**
 * Abstraction over the rate-limiting backend so the implementation can be chosen
 * by profile: a distributed {@link RedisRateLimiter} in the full stack, or an
 * {@link InMemoryRateLimiter} in the no-Docker {@code local} profile.
 */
public interface RateLimiter {

    RateLimitResult tryAcquire(String clientKey);
}
