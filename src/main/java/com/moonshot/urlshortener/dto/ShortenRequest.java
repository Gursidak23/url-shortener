package com.moonshot.urlshortener.dto;

import java.time.Instant;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ShortenRequest(

        @NotBlank
        @Size(max = 2048)
        String url,

        @Pattern(regexp = "^[0-9A-Za-z]{3,16}$",
                message = "customAlias must be 3-16 base62 characters")
        String customAlias,

        @Future
        Instant expiresAt) {
}
