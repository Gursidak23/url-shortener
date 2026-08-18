package com.moonshot.urlshortener.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "url_stats")
public class UrlStats {

    @Id
    @Column(name = "short_code", length = 16)
    private String shortCode;

    @Column(name = "click_count", nullable = false)
    private long clickCount;

    @Column(name = "last_accessed")
    private Instant lastAccessed;

    protected UrlStats() {
        // for JPA
    }

    public String getShortCode() {
        return shortCode;
    }

    public long getClickCount() {
        return clickCount;
    }

    public Instant getLastAccessed() {
        return lastAccessed;
    }
}
