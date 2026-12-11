package com.moonshot.urlshortener.dto;

import java.time.Instant;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Size;

/**
 * Partial update of a link. A {@code null} field means "leave unchanged";
 * {@code removeExpiry} clears the expiry (it cannot be expressed with a null).
 */
public record UpdateUrlRequest(

        @Size(max = 2048)
        String url,

        @Future
        Instant expiresAt,

        boolean removeExpiry) {
}
