package com.moonshot.urlshortener.analytics;

/**
 * Abstraction over how a redirect's {@link ClickEvent} is recorded, so the
 * transport can be chosen by profile: asynchronous Kafka publishing in the full
 * stack ({@link ClickEventProducer}), or a synchronous DB write in the no-Docker
 * {@code local} profile ({@link SyncClickPublisher}).
 */
public interface ClickPublisher {

    void publish(ClickEvent event);
}
