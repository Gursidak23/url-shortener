package com.moonshot.urlshortener.ratelimit;

public record RateLimitResult(
        boolean allowed,
        long limit,
        long remaining,
        long retryAfterSeconds) {
}
