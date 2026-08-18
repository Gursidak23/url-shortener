package com.moonshot.urlshortener.analytics;

import com.moonshot.urlshortener.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Fire-and-forget publisher for click events. Send failures are logged but never
 * propagated, so a Kafka outage degrades analytics without breaking redirects.
 */
@Component
@Profile("!local")
public class ClickEventProducer implements ClickPublisher {

    private static final Logger log = LoggerFactory.getLogger(ClickEventProducer.class);

    private final KafkaTemplate<String, ClickEvent> kafkaTemplate;
    private final String topic;

    public ClickEventProducer(KafkaTemplate<String, ClickEvent> kafkaTemplate, AppProperties properties) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = properties.analytics().topic();
    }

    @Override
    public void publish(ClickEvent event) {
        try {
            kafkaTemplate.send(topic, event.shortCode(), event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.warn("Failed to publish click event for {}: {}", event.shortCode(), ex.toString());
                        }
                    });
        } catch (RuntimeException ex) {
            log.warn("Error publishing click event for {}: {}", event.shortCode(), ex.toString());
        }
    }
}
