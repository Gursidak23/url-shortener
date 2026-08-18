package com.moonshot.urlshortener.dto;

import java.time.Instant;

import com.moonshot.urlshortener.domain.UrlMapping;

public record UrlMetadataResponse(
        String shortCode,
        String longUrl,
        boolean custom,
        boolean expired,
        Instant createdAt,
        Instant expiresAt) {

    public static UrlMetadataResponse from(UrlMapping mapping, Instant now) {
        return new UrlMetadataResponse(
                mapping.getShortCode(),
                mapping.getLongUrl(),
                mapping.isCustom(),
                mapping.isExpired(now),
                mapping.getCreatedAt(),
                mapping.getExpiresAt());
    }
}
