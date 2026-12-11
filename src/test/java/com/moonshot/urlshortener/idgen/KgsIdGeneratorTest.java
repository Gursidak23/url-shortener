package com.moonshot.urlshortener.idgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import com.moonshot.urlshortener.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class KgsIdGeneratorTest {

    private AppProperties props(long blockSize, long offset) {
        return new AppProperties(
                "http://localhost:8080",
                new AppProperties.Idgen("kgs", new AppProperties.Idgen.Kgs(blockSize, "kgs:counter")),
                new AppProperties.Shortcode(offset, 7),
                new AppProperties.Ratelimit(true, 100, 50, 120, List.of()),
                new AppProperties.Cache(new AppProperties.Cache.L1(1000, 300),
                        new AppProperties.Cache.L2(3600, 60)),
                new AppProperties.Sharding(150, List.of("shard-0")),
                new AppProperties.Analytics("click-events", 3, (short) 1),
                new AppProperties.Bloom(1000, 0.01));
    }

    @Test
    @SuppressWarnings("unchecked")
    void reservesBlocksAndHandsOutSequentialIds() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment(eq("kgs:counter"), eq(1000L))).thenReturn(1000L, 2000L);

        KgsIdGenerator generator = new KgsIdGenerator(redis, props(1000, 0));

        long[] ids = new long[1001];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = generator.nextId();
        }

        assertThat(ids[0]).isZero();
        assertThat(ids[999]).isEqualTo(999L);
        assertThat(ids[1000]).isEqualTo(1000L); // crossed into the second reserved block
        // 1001 ids required only two Redis round-trips.
        verify(ops, times(2)).increment("kgs:counter", 1000L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void appliesShortCodeOffset() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment(eq("kgs:counter"), eq(1000L))).thenReturn(1000L);

        KgsIdGenerator generator = new KgsIdGenerator(redis, props(1000, 56_800_235_584L));

        assertThat(generator.nextId()).isEqualTo(56_800_235_584L);
        assertThat(generator.nextId()).isEqualTo(56_800_235_585L);
    }
}
