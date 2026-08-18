package com.moonshot.urlshortener.analytics;

import java.time.Instant;

import com.moonshot.urlshortener.service.AnalyticsService;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Records clicks synchronously against the database. Used by the {@code local}
 * profile so analytics work end-to-end without Kafka. In the full stack the
 * asynchronous {@link ClickEventProducer} + consumer pipeline is used instead.
 */
@Component
@Profile("local")
public class SyncClickPublisher implements ClickPublisher {

    private final AnalyticsService analyticsService;

    public SyncClickPublisher(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @Override
    public void publish(ClickEvent event) {
        analyticsService.recordClick(event.shortCode(), Instant.ofEpochMilli(event.timestampMillis()));
    }
}
