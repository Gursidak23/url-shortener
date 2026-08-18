package com.moonshot.urlshortener.config;

import java.io.IOException;

import javax.sql.DataSource;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Boots a real, self-contained PostgreSQL instance for the {@code local} profile
 * so the whole app runs with no Docker and no manually installed services.
 *
 * <p>Zonky's embedded Postgres extracts a native binary to a temp dir and starts
 * it in-process. Using a genuine Postgres (rather than H2) keeps full fidelity
 * with production: the Flyway migration, the {@code INSERT ... ON CONFLICT}
 * upsert in {@code UrlStatsRepository}, and the {@code short_code_seq} sequence
 * all work unchanged.
 *
 * <p>Because this defines the primary {@link DataSource} bean, Spring Boot's
 * {@code DataSourceAutoConfiguration} backs off and Flyway/JPA use this instance.
 */
@Configuration
@Profile("local")
public class LocalDataSourceConfig {

    private static final Logger log = LoggerFactory.getLogger(LocalDataSourceConfig.class);

    @Bean(destroyMethod = "close")
    public EmbeddedPostgres embeddedPostgres() throws IOException {
        log.info("Starting embedded PostgreSQL for the 'local' profile (no Docker required)...");
        EmbeddedPostgres postgres = EmbeddedPostgres.builder().start();
        log.info("Embedded PostgreSQL is ready on port {}", postgres.getPort());
        return postgres;
    }

    @Bean
    public DataSource dataSource(EmbeddedPostgres embeddedPostgres) {
        return embeddedPostgres.getPostgresDatabase();
    }
}
