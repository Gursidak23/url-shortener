package com.moonshot.urlshortener.config;

import java.util.Map;

import com.moonshot.urlshortener.analytics.ClickEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;

/**
 * Kafka wiring for the analytics pipeline. Defines the click-events topic and a
 * strongly-typed {@code KafkaTemplate<String, ClickEvent>}. Defining our own
 * template makes Spring Boot back off its generic one, so injection is
 * unambiguous. The consumer side uses Boot's auto-configured listener factory
 * (see {@code spring.kafka.consumer.*} in application.yml).
 */
@Configuration
@EnableKafka
@Profile("!local")
public class KafkaConfig {

    @Bean
    public NewTopic clickEventsTopic(AppProperties properties) {
        AppProperties.Analytics analytics = properties.analytics();
        return TopicBuilder.name(analytics.topic())
                .partitions(analytics.partitions())
                .replicas(analytics.replicas())
                .build();
    }

    @Bean
    public ProducerFactory<String, ClickEvent> clickEventProducerFactory(KafkaProperties kafkaProperties,
            SslBundles sslBundles) {
        // Start from Boot's spring.kafka.* producer settings so security/TLS/SASL
        // options (needed by managed brokers such as Aiven) are not dropped.
        Map<String, Object> config = kafkaProperties.buildProducerProperties(sslBundles);
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        return new DefaultKafkaProducerFactory<>(config);
    }

    @Bean
    public KafkaTemplate<String, ClickEvent> clickEventKafkaTemplate(
            ProducerFactory<String, ClickEvent> clickEventProducerFactory) {
        return new KafkaTemplate<>(clickEventProducerFactory);
    }
}
