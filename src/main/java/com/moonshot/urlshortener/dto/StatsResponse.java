package com.moonshot.urlshortener.dto;

import java.time.Instant;

public record StatsResponse(
        String shortCode,
        long clickCount,
        Instant lastAccessed) {
}
