package com.moonshot.urlshortener.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/**
 * Loads application-aiven.yml with fake connection values and checks that every
 * setting binds to the property Spring actually reads (a typo in a YAML key would
 * otherwise be ignored silently and only fail against the real broker).
 */
class AivenProfileConfigTest {

    private Binder binder;

    @BeforeEach
    void loadProfile() throws IOException {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("fake-env", Map.of(
                "DATABASE_URL", "jdbc:postgresql://pg.example.com:1234/urlshortener?sslmode=require",
                "DATABASE_USERNAME", "avnadmin",
                "DATABASE_PASSWORD", "pg-secret",
                "VALKEY_HOST", "valkey.example.com",
                "VALKEY_PORT", "2345",
                "VALKEY_PASSWORD", "valkey-secret",
                "KAFKA_BOOTSTRAP_SERVERS", "kafka.example.com:3456",
                "KAFKA_CA_CERT", "ca-pem",
                "KAFKA_ACCESS_CERT", "cert-pem",
                "KAFKA_ACCESS_KEY", "key-pem")));
        for (PropertySource<?> source : new YamlPropertySourceLoader()
                .load("aiven", new ClassPathResource("application-aiven.yml"))) {
            env.getPropertySources().addLast(source);
        }
        binder = Binder.get(env);
    }

    @Test
    void kafkaUsesMutualTlsWithPemCertificates() {
        KafkaProperties kafka = binder.bind("spring.kafka", KafkaProperties.class).get();
        Map<String, Object> producer = kafka.buildProducerProperties(null);

        assertThat(kafka.getBootstrapServers()).containsExactly("kafka.example.com:3456");
        assertThat(producer)
                .containsEntry("security.protocol", "SSL")
                .containsEntry("ssl.truststore.type", "PEM")
                .containsEntry("ssl.truststore.certificates", "ca-pem")
                .containsEntry("ssl.keystore.type", "PEM")
                .containsEntry("ssl.keystore.certificate.chain", "cert-pem")
                .containsEntry("ssl.keystore.key", "key-pem");
    }

    @Test
    void valkeyConnectsOverTlsWithPassword() {
        RedisProperties redis = binder.bind("spring.data.redis", RedisProperties.class).get();

        assertThat(redis.getHost()).isEqualTo("valkey.example.com");
        assertThat(redis.getPort()).isEqualTo(2345);
        assertThat(redis.getUsername()).isEqualTo("default");
        assertThat(redis.getPassword()).isEqualTo("valkey-secret");
        assertThat(redis.getSsl().isEnabled()).isTrue();
    }

    @Test
    void postgresUsesSmallPoolForFreeTierConnectionLimit() {
        DataSourceProperties ds = binder.bind("spring.datasource", DataSourceProperties.class).get();

        assertThat(ds.getUrl()).isEqualTo("jdbc:postgresql://pg.example.com:1234/urlshortener?sslmode=require");
        assertThat(ds.getUsername()).isEqualTo("avnadmin");
        assertThat(ds.getPassword()).isEqualTo("pg-secret");
        assertThat(binder.bind("spring.datasource.hikari.maximum-pool-size", Integer.class).get()).isEqualTo(5);
    }

    @Test
    void clickEventsTopicFitsFreeTierPartitionCap() {
        assertThat(binder.bind("app.analytics.partitions", Integer.class).get()).isEqualTo(2);
    }
}
