package com.moonshot.urlshortener.dto;

import java.time.Instant;

/**
 * A row in the "recent links" dashboard: the mapping plus its merged click stats.
 * {@code owner} is the creator's username (null for links older than accounts).
 */
public record UrlListItemResponse(
        String shortCode,
        String shortUrl,
        String longUrl,
        boolean custom,
        boolean expired,
        Instant createdAt,
        Instant expiresAt,
        long clickCount,
        Instant lastAccessed,
        String owner) {
}
