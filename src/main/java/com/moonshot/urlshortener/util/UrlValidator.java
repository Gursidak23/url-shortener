package com.moonshot.urlshortener.util;

import java.net.URI;

/**
 * Lightweight URL validation: requires an absolute http(s) URL with a host.
 * Kept dependency-free and deterministic so it is trivial to unit test.
 */
public final class UrlValidator {

    private UrlValidator() {
    }

    public static boolean isValid(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(url.trim());
            String scheme = uri.getScheme();
            if (scheme == null) {
                return false;
            }
            scheme = scheme.toLowerCase();
            if (!scheme.equals("http") && !scheme.equals("https")) {
                return false;
            }
            return uri.getHost() != null && !uri.getHost().isBlank();
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
