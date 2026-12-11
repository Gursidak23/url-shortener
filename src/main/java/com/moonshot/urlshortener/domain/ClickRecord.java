package com.moonshot.urlshortener.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One recorded redirect, reduced to the coarse dimensions the activity view
 * charts. See {@code V2__click_events.sql} for what is intentionally not kept.
 */
@Entity
@Table(name = "click_event")
public class ClickRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "short_code", nullable = false, length = 16)
    private String shortCode;

    @Column(name = "clicked_at", nullable = false)
    private Instant clickedAt;

    @Column(name = "referrer_host", length = 255)
    private String referrerHost;

    @Column(name = "device", nullable = false, length = 16)
    private String device;

    @Column(name = "browser", nullable = false, length = 32)
    private String browser;

    protected ClickRecord() {
        // for JPA
    }

    public ClickRecord(String shortCode, Instant clickedAt, String referrerHost, String device, String browser) {
        this.shortCode = shortCode;
        this.clickedAt = clickedAt;
        this.referrerHost = referrerHost;
        this.device = device;
        this.browser = browser;
    }

    public String getShortCode() {
        return shortCode;
    }

    public Instant getClickedAt() {
        return clickedAt;
    }

    public String getReferrerHost() {
        return referrerHost;
    }

    public String getDevice() {
        return device;
    }

    public String getBrowser() {
        return browser;
    }
}
