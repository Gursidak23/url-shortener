package com.moonshot.urlshortener.config;

import com.moonshot.urlshortener.idgen.DbSequenceIdGenerator;
import com.moonshot.urlshortener.idgen.IdGenerator;
import com.moonshot.urlshortener.idgen.KgsIdGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Selects the active {@link IdGenerator} from {@code app.idgen.strategy}:
 * {@code db} (Postgres sequence) or {@code kgs} (Redis range reservation).
 */
@Configuration
public class IdGeneratorConfig {

    private static final Logger log = LoggerFactory.getLogger(IdGeneratorConfig.class);

    @Bean
    public IdGenerator idGenerator(AppProperties properties, JdbcTemplate jdbcTemplate,
                                   ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        String strategy = properties.idgen().strategy();
        log.info("Configuring IdGenerator strategy='{}'", strategy);
        return switch (strategy == null ? "db" : strategy.toLowerCase()) {
            case "kgs" -> new KgsIdGenerator(redisTemplateProvider.getObject(), properties);
            default -> new DbSequenceIdGenerator(jdbcTemplate, properties);
        };
    }
}
