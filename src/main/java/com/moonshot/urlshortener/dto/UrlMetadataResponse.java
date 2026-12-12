package com.moonshot.urlshortener.dto;

import java.time.Instant;

import com.moonshot.urlshortener.domain.UrlMapping;

public record UrlMetadataResponse(
        String shortCode,
        String shortUrl,
        String longUrl,
        boolean custom,
        boolean expired,
        Instant createdAt,
        Instant expiresAt,
        String owner) {

    public static UrlMetadataResponse from(UrlMapping mapping, Instant now, String baseUrl, String owner) {
        return new UrlMetadataResponse(
                mapping.getShortCode(),
                baseUrl + "/" + mapping.getShortCode(),
                mapping.getLongUrl(),
                mapping.isCustom(),
                mapping.isExpired(now),
                mapping.getCreatedAt(),
                mapping.getExpiresAt(),
                owner);
    }
}
