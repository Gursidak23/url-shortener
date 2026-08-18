package com.moonshot.urlshortener.idgen;

import com.moonshot.urlshortener.config.AppProperties;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Key Generation Service strategy.
 *
 * <p>Each application instance reserves a contiguous <em>block</em> of ids with a
 * single atomic Redis {@code INCRBY} (e.g. 1000 ids), then hands them out from
 * memory. This cuts the per-request coordination from one network round-trip
 * (the DB-sequence approach) to roughly one per {@code blockSize} requests, while
 * still guaranteeing globally unique, collision-free ids across all instances.
 *
 * <p>Trade-off: ids reserved but unused on a crash are simply skipped (gaps are
 * harmless for short codes). To migrate from the DB-sequence strategy, seed the
 * Redis counter above the sequence's current value so the two never overlap.
 */
public class KgsIdGenerator implements IdGenerator {

    private final StringRedisTemplate redis;
    private final String key;
    private final long blockSize;
    private final long offset;

    private long current;
    private long max;

    public KgsIdGenerator(StringRedisTemplate redis, AppProperties properties) {
        this.redis = redis;
        this.key = properties.idgen().kgs().key();
        this.blockSize = properties.idgen().kgs().blockSize();
        this.offset = properties.shortcode().offset();
        this.current = 0;
        this.max = 0;
    }

    @Override
    public synchronized long nextId() {
        if (current >= max) {
            Long end = redis.opsForValue().increment(key, blockSize);
            if (end == null) {
                throw new IllegalStateException("KGS counter INCRBY returned null for key " + key);
            }
            max = end;
            current = end - blockSize;
        }
        return offset + current++;
    }
}
