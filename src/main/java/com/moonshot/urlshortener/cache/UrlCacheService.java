package com.moonshot.urlshortener.cache;

import java.time.Duration;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.moonshot.urlshortener.config.AppProperties;
import com.moonshot.urlshortener.domain.UrlMapping;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Two-tier, read-through cache for short-code -> target URL.
 *
 * <ul>
 *   <li><b>L1</b>: in-process Caffeine cache (nanosecond lookups, bounded size).</li>
 *   <li><b>L2</b>: Redis, shared across all app instances.</li>
 * </ul>
 *
 * Supports <b>negative caching</b> (remember "not found" briefly to shield the DB
 * from repeated lookups of bogus codes) and stores the expiry alongside the URL so
 * expiry is enforced at read time regardless of cache TTL. All Redis calls are
 * fail-open: a Redis blip degrades to a DB hit rather than an error.
 */
@Service
public class UrlCacheService {

    private static final Logger log = LoggerFactory.getLogger(UrlCacheService.class);
    private static final String NEGATIVE = "\u0000NF";
    private static final char SEP = '|';
    private static final String KEY_PREFIX = "url:";

    public enum Status { HIT, NEGATIVE, MISS }

    public record Lookup(Status status, String longUrl) {
        static final Lookup MISS = new Lookup(Status.MISS, null);
        static final Lookup NEGATIVE_RESULT = new Lookup(Status.NEGATIVE, null);

        static Lookup hit(String url) {
            return new Lookup(Status.HIT, url);
        }
    }

    private final com.github.benmanes.caffeine.cache.Cache<String, String> l1;
    private final StringRedisTemplate redis;
    private final Duration l2Ttl;
    private final Duration negativeTtl;

    private final Counter hitL1;
    private final Counter hitL2;
    private final Counter negativeHits;
    private final Counter misses;

    public UrlCacheService(AppProperties properties, ObjectProvider<StringRedisTemplate> redisProvider,
                           MeterRegistry meterRegistry) {
        // Redis (L2) is optional: when it is not configured (e.g. the 'local' profile)
        // the cache transparently degrades to L1 (Caffeine) only.
        this.redis = redisProvider.getIfAvailable();
        if (this.redis == null) {
            log.info("Redis not configured; URL cache running with L1 (Caffeine) only.");
        }
        this.l1 = Caffeine.newBuilder()
                .maximumSize(properties.cache().l1().maxSize())
                .expireAfterWrite(Duration.ofSeconds(properties.cache().l1().ttlSeconds()))
                .recordStats()
                .build();
        this.l2Ttl = Duration.ofSeconds(properties.cache().l2().ttlSeconds());
        this.negativeTtl = Duration.ofSeconds(properties.cache().l2().negativeTtlSeconds());

        this.hitL1 = Counter.builder("urlshortener.cache.hit").tag("tier", "l1").register(meterRegistry);
        this.hitL2 = Counter.builder("urlshortener.cache.hit").tag("tier", "l2").register(meterRegistry);
        this.negativeHits = Counter.builder("urlshortener.cache.negative").register(meterRegistry);
        this.misses = Counter.builder("urlshortener.cache.miss").register(meterRegistry);
    }

    public Lookup get(String code) {
        String v1 = l1.getIfPresent(code);
        if (v1 != null) {
            Lookup r = decode(code, v1);
            if (r != null) {
                count("l1", r);
                return r;
            }
            // Expired entry was evicted by decode(); fall through to a miss.
            misses.increment();
            return Lookup.MISS;
        }

        String v2 = safeGet(key(code));
        if (v2 != null) {
            l1.put(code, v2);
            Lookup r = decode(code, v2);
            if (r != null) {
                count("l2", r);
                return r;
            }
            misses.increment();
            return Lookup.MISS;
        }

        misses.increment();
        return Lookup.MISS;
    }

    public void put(String code, UrlMapping mapping) {
        String encoded = encode(mapping);
        l1.put(code, encoded);
        safeSet(key(code), encoded, l2Ttl);
    }

    public void putNegative(String code) {
        l1.put(code, NEGATIVE);
        safeSet(key(code), NEGATIVE, negativeTtl);
    }

    public void evict(String code) {
        l1.invalidate(code);
        if (redis == null) {
            return;
        }
        try {
            redis.delete(key(code));
        } catch (RuntimeException ex) {
            log.debug("Redis evict failed for {}: {}", code, ex.getMessage());
        }
    }

    private void count(String tier, Lookup result) {
        if (result.status() == Status.NEGATIVE) {
            negativeHits.increment();
        } else if ("l1".equals(tier)) {
            hitL1.increment();
        } else {
            hitL2.increment();
        }
    }

    /** @return the Lookup, or {@code null} if the entry was present but expired (and has been evicted). */
    private Lookup decode(String code, String value) {
        if (NEGATIVE.equals(value)) {
            return Lookup.NEGATIVE_RESULT;
        }
        int sep = value.indexOf(SEP);
        if (sep < 0) {
            return Lookup.NEGATIVE_RESULT;
        }
        long expiresAtMillis;
        try {
            expiresAtMillis = Long.parseLong(value.substring(0, sep));
        } catch (NumberFormatException ex) {
            return Lookup.NEGATIVE_RESULT;
        }
        String url = value.substring(sep + 1);
        if (expiresAtMillis != 0 && expiresAtMillis < System.currentTimeMillis()) {
            evict(code);
            return null;
        }
        return Lookup.hit(url);
    }

    private String encode(UrlMapping mapping) {
        long expiresAtMillis = mapping.getExpiresAt() == null ? 0L : mapping.getExpiresAt().toEpochMilli();
        return expiresAtMillis + String.valueOf(SEP) + mapping.getLongUrl();
    }

    private String key(String code) {
        return KEY_PREFIX + code;
    }

    private String safeGet(String key) {
        if (redis == null) {
            return null;
        }
        try {
            return redis.opsForValue().get(key);
        } catch (RuntimeException ex) {
            log.debug("Redis GET failed for {}: {}", key, ex.getMessage());
            return null;
        }
    }

    private void safeSet(String key, String value, Duration ttl) {
        if (redis == null) {
            return;
        }
        try {
            redis.opsForValue().set(key, value, ttl);
        } catch (RuntimeException ex) {
            log.debug("Redis SET failed for {}: {}", key, ex.getMessage());
        }
    }
}
