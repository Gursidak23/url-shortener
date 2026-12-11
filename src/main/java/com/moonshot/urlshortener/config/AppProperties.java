package com.moonshot.urlshortener.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Strongly-typed configuration for the application, bound from the {@code app.*}
 * namespace. Uses constructor binding (records) with sensible defaults so the
 * service runs out of the box and every knob is overridable via config.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @DefaultValue("http://localhost:8080") String baseUrl,
        @DefaultValue Idgen idgen,
        @DefaultValue Shortcode shortcode,
        @DefaultValue Ratelimit ratelimit,
        @DefaultValue Cache cache,
        @DefaultValue Sharding sharding,
        @DefaultValue Analytics analytics,
        @DefaultValue Bloom bloom) {

    public record Idgen(
            @DefaultValue("db") String strategy,
            @DefaultValue Kgs kgs) {

        public record Kgs(
                @DefaultValue("1000") long blockSize,
                @DefaultValue("kgs:counter") String key) {
        }
    }

    public record Shortcode(
            @DefaultValue("56800235584") long offset,
            @DefaultValue("7") int minLength) {
    }

    public record Ratelimit(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("100") long capacity,
            @DefaultValue("50") double refillPerSecond,
            @DefaultValue("120") long ttlSeconds,
            // Keys that get their own bucket via X-API-Key; any other key is ignored.
            @DefaultValue List<String> apiKeys) {
    }

    public record Cache(
            @DefaultValue L1 l1,
            @DefaultValue L2 l2) {

        public record L1(
                @DefaultValue("100000") long maxSize,
                @DefaultValue("300") long ttlSeconds) {
        }

        public record L2(
                @DefaultValue("3600") long ttlSeconds,
                @DefaultValue("60") long negativeTtlSeconds) {
        }
    }

    public record Sharding(
            @DefaultValue("150") int virtualNodes,
            @DefaultValue({"shard-0", "shard-1", "shard-2"}) List<String> shards) {
    }

    public record Analytics(
            @DefaultValue("click-events") String topic,
            @DefaultValue("3") int partitions,
            @DefaultValue("1") short replicas) {
    }

    public record Bloom(
            @DefaultValue("1000000") long expectedInsertions,
            @DefaultValue("0.01") double falsePositiveRate) {
    }
}
