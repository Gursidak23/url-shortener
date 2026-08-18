package com.moonshot.urlshortener.analytics;

import java.time.Instant;

import com.moonshot.urlshortener.service.AnalyticsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
public class ClickEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(ClickEventConsumer.class);

    private final AnalyticsService analyticsService;

    public ClickEventConsumer(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @KafkaListener(topics = "${app.analytics.topic}", groupId = "${spring.kafka.consumer.group-id}")
    public void onClickEvent(ClickEvent event) {
        try {
            analyticsService.recordClick(event.shortCode(), Instant.ofEpochMilli(event.timestampMillis()));
        } catch (RuntimeException ex) {
            log.warn("Failed to record click for {}: {}", event.shortCode(), ex.toString());
        }
    }
}
