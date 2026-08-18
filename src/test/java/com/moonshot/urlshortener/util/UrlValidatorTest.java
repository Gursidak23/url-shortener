package com.moonshot.urlshortener.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UrlValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "http://example.com",
            "https://example.com/path?q=1&r=2",
            "https://sub.domain.io",
            "HTTP://Example.COM"
    })
    void acceptsValidHttpUrls(String url) {
        assertThat(UrlValidator.isValid(url)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ftp://example.com",
            "example.com",
            "http://",
            "not a url",
            "javascript:alert(1)"
    })
    void rejectsInvalidUrls(String url) {
        assertThat(UrlValidator.isValid(url)).isFalse();
    }

    @Test
    void rejectsNullAndBlank() {
        assertThat(UrlValidator.isValid(null)).isFalse();
        assertThat(UrlValidator.isValid("   ")).isFalse();
    }
}
