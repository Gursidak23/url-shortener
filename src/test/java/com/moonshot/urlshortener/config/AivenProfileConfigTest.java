package com.moonshot.urlshortener.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

/**
 * Activates the Aiven profiles through Spring Boot's real config loading (profile
 * groups included) with fake connection values, and checks that every setting
 * reaches the property the clients actually read. A typo in a YAML key would
 * otherwise be ignored silently and only fail against the real services.
 */
class AivenProfileConfigTest {

    /** No beans: only the Environment (application*.yml + arguments) is of interest. */
    @Configuration(proxyBeanMethods = false)
    static class NoBeans {
    }

    private static final Map<String, String> FAKE_ENV = Map.ofEntries(
            Map.entry("DATABASE_URL", "jdbc:postgresql://pg.example.com:1234/urlshortener?sslmode=require"),
            Map.entry("DATABASE_USERNAME", "avnadmin"),
            Map.entry("DATABASE_PASSWORD", "pg-secret"),
            Map.entry("VALKEY_HOST", "valkey.example.com"),
            Map.entry("VALKEY_PORT", "2345"),
            Map.entry("VALKEY_PASSWORD", "valkey-secret"),
            Map.entry("KAFKA_BOOTSTRAP_SERVERS", "kafka.example.com:3456"),
            Map.entry("KAFKA_CA_CERT", "ca-pem"),
            Map.entry("KAFKA_ACCESS_CERT", "cert-pem"),
            Map.entry("KAFKA_ACCESS_KEY", "key-pem"),
            Map.entry("KAFKA_USERNAME", "avnadmin"),
            Map.entry("KAFKA_PASSWORD", "kafka-secret"));

    private static Binder environmentFor(String profile, String... unsetEnv) {
        List<String> args = new ArrayList<>();
        args.add("--spring.profiles.active=" + profile);
        FAKE_ENV.forEach((key, value) -> {
            if (!List.of(unsetEnv).contains(key)) {
                args.add("--" + key + "=" + value);
            }
        });
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(NoBeans.class)
                .web(WebApplicationType.NONE)
                .logStartupInfo(false)
                .run(args.toArray(String[]::new))) {
            return Binder.get(context.getEnvironment());
        }
    }

    private static Map<String, Object> kafkaProducerConfig(Binder binder) {
        return binder.bind("spring.kafka", KafkaProperties.class).get().buildProducerProperties(null);
    }

    @Test
    void aivenProfileUsesClientCertificateLogin() {
        Map<String, Object> producer = kafkaProducerConfig(environmentFor("aiven"));

        assertThat(producer)
                .containsEntry("bootstrap.servers", List.of("kafka.example.com:3456"))
                .containsEntry("security.protocol", "SSL")
                .containsEntry("ssl.truststore.type", "PEM")
                .containsEntry("ssl.truststore.certificates", "ca-pem")
                .containsEntry("ssl.keystore.type", "PEM")
                .containsEntry("ssl.keystore.certificate.chain", "cert-pem")
                .containsEntry("ssl.keystore.key", "key-pem")
                .doesNotContainKey("sasl.jaas.config");
    }

    @Test
    void aivenSaslProfileUsesUsernameAndPasswordLogin() {
        // SASL users have no access certificate or key to provide.
        Map<String, Object> producer = kafkaProducerConfig(
                environmentFor("aiven-sasl", "KAFKA_ACCESS_CERT", "KAFKA_ACCESS_KEY"));

        assertThat(producer)
                .containsEntry("bootstrap.servers", List.of("kafka.example.com:3456"))
                .containsEntry("security.protocol", "SASL_SSL")
                .containsEntry("sasl.mechanism", "SCRAM-SHA-256")
                .containsEntry("ssl.truststore.type", "PEM")
                .containsEntry("ssl.truststore.certificates", "ca-pem")
                .doesNotContainKey("ssl.keystore.type")
                .doesNotContainKey("ssl.keystore.key");
        assertThat((String) producer.get("sasl.jaas.config"))
                .isEqualTo("org.apache.kafka.common.security.scram.ScramLoginModule required "
                        + "username=\"avnadmin\" password=\"kafka-secret\";");
    }

    @Test
    void saslMechanismCanBeChanged() {
        Binder binder = environmentFor("aiven-sasl", "KAFKA_ACCESS_CERT", "KAFKA_ACCESS_KEY");
        assertThat(kafkaProducerConfig(binder)).containsEntry("sasl.mechanism", "SCRAM-SHA-256");

        List<String> args = new ArrayList<>(List.of("--spring.profiles.active=aiven-sasl",
                "--KAFKA_SASL_MECHANISM=SCRAM-SHA-512"));
        FAKE_ENV.forEach((key, value) -> args.add("--" + key + "=" + value));
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(NoBeans.class)
                .web(WebApplicationType.NONE).logStartupInfo(false).run(args.toArray(String[]::new))) {
            assertThat(kafkaProducerConfig(Binder.get(context.getEnvironment())))
                    .containsEntry("sasl.mechanism", "SCRAM-SHA-512");
        }
    }

    @Test
    void bothModesConnectValkeyOverTlsWithPassword() {
        for (String profile : List.of("aiven", "aiven-sasl")) {
            RedisProperties redis = environmentFor(profile).bind("spring.data.redis", RedisProperties.class).get();

            assertThat(redis.getHost()).as(profile).isEqualTo("valkey.example.com");
            assertThat(redis.getPort()).as(profile).isEqualTo(2345);
            assertThat(redis.getUsername()).as(profile).isEqualTo("default");
            assertThat(redis.getPassword()).as(profile).isEqualTo("valkey-secret");
            assertThat(redis.getSsl().isEnabled()).as(profile).isTrue();
        }
    }

    @Test
    void bothModesUsePostgresWithSmallPool() {
        for (String profile : List.of("aiven", "aiven-sasl")) {
            Binder binder = environmentFor(profile);
            DataSourceProperties ds = binder.bind("spring.datasource", DataSourceProperties.class).get();

            assertThat(ds.getUrl()).as(profile)
                    .isEqualTo("jdbc:postgresql://pg.example.com:1234/urlshortener?sslmode=require");
            assertThat(ds.getUsername()).as(profile).isEqualTo("avnadmin");
            assertThat(ds.getPassword()).as(profile).isEqualTo("pg-secret");
            assertThat(binder.bind("spring.datasource.hikari.maximum-pool-size", Integer.class).get())
                    .as(profile).isEqualTo(5);
        }
    }

    @Test
    void bothModesFitTheFreeTierPartitionCap() {
        for (String profile : List.of("aiven", "aiven-sasl")) {
            assertThat(environmentFor(profile).bind("app.analytics.partitions", Integer.class).get())
                    .as(profile).isEqualTo(2);
        }
    }
}
