package com.moonshot.urlshortener.analytics;

/**
 * A single redirect/click, published to Kafka and consumed asynchronously so the
 * redirect hot path never blocks on analytics writes. Uses epoch-millis (not
 * Instant) to keep JSON (de)serialization trivial across the Kafka boundary.
 */
public record ClickEvent(
        String shortCode,
        long timestampMillis,
        String userAgent,
        String referer,
        String ip) {
}
