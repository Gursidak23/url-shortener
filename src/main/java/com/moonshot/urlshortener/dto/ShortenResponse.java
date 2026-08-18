package com.moonshot.urlshortener.dto;

import java.time.Instant;

import com.moonshot.urlshortener.domain.UrlMapping;

public record ShortenResponse(
        String shortCode,
        String shortUrl,
        String longUrl,
        boolean custom,
        Instant createdAt,
        Instant expiresAt) {

    public static ShortenResponse from(UrlMapping mapping, String baseUrl) {
        return new ShortenResponse(
                mapping.getShortCode(),
                baseUrl + "/" + mapping.getShortCode(),
                mapping.getLongUrl(),
                mapping.isCustom(),
                mapping.getCreatedAt(),
                mapping.getExpiresAt());
    }
}
