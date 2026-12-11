package com.moonshot.urlshortener.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import com.moonshot.urlshortener.analytics.ClickEvent;
import com.moonshot.urlshortener.support.TestProps;
import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.kafka.core.ProducerFactory;

class KafkaConfigTest {

    private final KafkaConfig config = new KafkaConfig();

    @Test
    void producerFactoryAppliesSecurityAndClientPropertiesFromSpringConfig() {
        // Managed brokers (e.g. Aiven) require TLS + auth configured via spring.kafka.*;
        // the producer must not silently drop those settings.
        KafkaProperties props = new KafkaProperties();
        props.setBootstrapServers(List.of("broker.example.com:12345"));
        props.getSecurity().setProtocol("SSL");
        props.getSsl().setTrustStoreType("PEM");
        props.getProperties().put("ssl.endpoint.identification.algorithm", "https");

        ProducerFactory<String, ClickEvent> factory = config.clickEventProducerFactory(props, null);
        Map<String, Object> producerConfig = factory.getConfigurationProperties();

        assertThat(producerConfig)
                .containsEntry("security.protocol", "SSL")
                .containsEntry("ssl.truststore.type", "PEM")
                .containsEntry("ssl.endpoint.identification.algorithm", "https")
                .containsEntry("bootstrap.servers", List.of("broker.example.com:12345"));
    }

    @Test
    void clickEventsTopicUsesConfiguredPartitionsAndReplicas() {
        // Aiven's free Kafka caps topics at 2 partitions, so this must be configurable.
        AppProperties.Analytics analytics = new AppProperties.Analytics("click-events", 2, (short) 3);

        NewTopic topic = config.clickEventsTopic(TestProps.withAnalytics(analytics));

        assertThat(topic.name()).isEqualTo("click-events");
        assertThat(topic.numPartitions()).isEqualTo(2);
        assertThat(topic.replicationFactor()).isEqualTo((short) 3);
    }
}
