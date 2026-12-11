package com.moonshot.urlshortener.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for integration tests. Spins up Postgres + Redis + Kafka via
 * Testcontainers and wires their connection details into Spring. The whole class
 * is skipped automatically when Docker is unavailable, so {@code mvn test} (unit
 * tests) runs everywhere; {@code mvn verify} runs these when Docker is present.
 *
 * <p>These are "singleton containers" (see the Testcontainers docs): started once
 * from a static initializer and never stopped by JUnit, so they are shared by
 * every IT class in the JVM. They are deliberately NOT annotated with
 * {@code @Container} - that annotation ties a static field's lifecycle to the
 * owning test class (stopped in that class's AfterAll and restarted fresh, on a
 * new port, for the next class), which fights with Spring's ApplicationContext
 * caching: a context cached for one IT class would keep pointing at a container
 * a later class had already torn down and replaced, breaking every DB call.
 */
// The app defaults to the 'local' profile (embedded Postgres, no Redis/Kafka).
// Integration tests need the real Redis/Kafka beans, so they run under the
// non-local 'full' profile; Testcontainers connection details are injected below.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("full")
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractIntegrationTest {

    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("urlshortener")
                    .withUsername("urlshortener")
                    .withPassword("urlshortener");

    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
                    .withExposedPorts(6379);

    static final KafkaContainer KAFKA =
            new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    static {
        POSTGRES.start();
        REDIS.start();
        KAFKA.start();
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.user.name", () -> TestOwner.USERNAME);
        registry.add("spring.security.user.password", () -> TestOwner.PASSWORD);
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }
}
