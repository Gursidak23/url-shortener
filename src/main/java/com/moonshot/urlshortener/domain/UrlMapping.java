package com.moonshot.urlshortener.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "url_mapping")
public class UrlMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "short_code", nullable = false, length = 16, unique = true)
    private String shortCode;

    @Column(name = "long_url", nullable = false)
    private String longUrl;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "is_custom", nullable = false)
    private boolean custom;

    /** The account that created the link; null only for links older than accounts. */
    @Column(name = "owner_id")
    private Long ownerId;

    protected UrlMapping() {
        // for JPA
    }

    public UrlMapping(String shortCode, String longUrl, Instant createdAt, Instant expiresAt, boolean custom) {
        this(shortCode, longUrl, createdAt, expiresAt, custom, null);
    }

    public UrlMapping(String shortCode, String longUrl, Instant createdAt, Instant expiresAt, boolean custom,
                      Long ownerId) {
        this.shortCode = shortCode;
        this.longUrl = longUrl;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.custom = custom;
        this.ownerId = ownerId;
    }

    public Long getId() {
        return id;
    }

    public String getShortCode() {
        return shortCode;
    }

    public String getLongUrl() {
        return longUrl;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public boolean isCustom() {
        return custom;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public void setLongUrl(String longUrl) {
        this.longUrl = longUrl;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public boolean isExpired(Instant now) {
        return expiresAt != null && expiresAt.isBefore(now);
    }
}
