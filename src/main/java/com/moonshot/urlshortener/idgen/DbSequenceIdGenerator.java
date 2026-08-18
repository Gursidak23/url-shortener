package com.moonshot.urlshortener.idgen;

import com.moonshot.urlshortener.config.AppProperties;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Simple, correct id generation backed by a Postgres sequence. Every call does
 * one round-trip ({@code SELECT nextval(...)}). Great for the MVP; the KGS
 * strategy reduces this to one round-trip per block of ids.
 */
public class DbSequenceIdGenerator implements IdGenerator {

    private final JdbcTemplate jdbcTemplate;
    private final long offset;

    public DbSequenceIdGenerator(JdbcTemplate jdbcTemplate, AppProperties properties) {
        this.jdbcTemplate = jdbcTemplate;
        this.offset = properties.shortcode().offset();
    }

    @Override
    public long nextId() {
        Long seq = jdbcTemplate.queryForObject("SELECT nextval('short_code_seq')", Long.class);
        return offset + (seq == null ? 0L : seq);
    }
}
