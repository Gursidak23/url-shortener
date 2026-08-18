package com.moonshot.urlshortener.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;

import com.moonshot.urlshortener.domain.UrlMapping;
import com.moonshot.urlshortener.support.TestProps;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class UrlCacheServiceTest {

    private StringRedisTemplate redis;
    private ValueOperations<String, String> ops;
    private UrlCacheService cache;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        ops = mock(ValueOperations.class);
        lenient().when(redis.opsForValue()).thenReturn(ops);
        ObjectProvider<StringRedisTemplate> redisProvider = mock(ObjectProvider.class);
        when(redisProvider.getIfAvailable()).thenReturn(redis);
        cache = new UrlCacheService(TestProps.defaults(), redisProvider, new SimpleMeterRegistry());
    }

    @Test
    void putThenGetServesFromL1() {
        UrlMapping mapping = new UrlMapping("a", "https://a.com", Instant.now(), null, false);
        cache.put("a", mapping);

        UrlCacheService.Lookup lookup = cache.get("a");

        assertThat(lookup.status()).isEqualTo(UrlCacheService.Status.HIT);
        assertThat(lookup.longUrl()).isEqualTo("https://a.com");
    }

    @Test
    void missWhenAbsentEverywhere() {
        when(ops.get("url:none")).thenReturn(null);

        assertThat(cache.get("none").status()).isEqualTo(UrlCacheService.Status.MISS);
    }

    @Test
    void negativeCachingReturnsNegative() {
        cache.putNegative("neg");

        assertThat(cache.get("neg").status()).isEqualTo(UrlCacheService.Status.NEGATIVE);
    }

    @Test
    void l2HitPopulatesAndReturnsHit() {
        when(ops.get("url:l2")).thenReturn("0|https://l2.com");

        UrlCacheService.Lookup lookup = cache.get("l2");

        assertThat(lookup.status()).isEqualTo(UrlCacheService.Status.HIT);
        assertThat(lookup.longUrl()).isEqualTo("https://l2.com");
    }

    @Test
    void expiredCachedEntryIsTreatedAsMiss() {
        long past = System.currentTimeMillis() - 10_000;
        when(ops.get("url:exp")).thenReturn(past + "|https://old.com");

        assertThat(cache.get("exp").status()).isEqualTo(UrlCacheService.Status.MISS);
    }
}
