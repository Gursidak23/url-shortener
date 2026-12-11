package com.moonshot.urlshortener.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.moonshot.urlshortener.config.AppProperties;
import org.junit.jupiter.api.Test;

class InMemoryRateLimiterTest {

    @Test
    void allowsUpToCapacityThenRejects() {
        InMemoryRateLimiter limiter = limiterWith(new AppProperties.Ratelimit(true, 3, 0.0001, 120, List.of()));

        assertThat(limiter.tryAcquire("ip:1.2.3.4").allowed()).isTrue();
        assertThat(limiter.tryAcquire("ip:1.2.3.4").allowed()).isTrue();
        assertThat(limiter.tryAcquire("ip:1.2.3.4").allowed()).isTrue();

        RateLimitResult denied = limiter.tryAcquire("ip:1.2.3.4");
        assertThat(denied.allowed()).isFalse();
        assertThat(denied.retryAfterSeconds()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void bucketsAreIsolatedPerClient() {
        InMemoryRateLimiter limiter = limiterWith(new AppProperties.Ratelimit(true, 1, 0.0001, 120, List.of()));

        assertThat(limiter.tryAcquire("ip:1.1.1.1").allowed()).isTrue();
        assertThat(limiter.tryAcquire("ip:1.1.1.1").allowed()).isFalse();
        assertThat(limiter.tryAcquire("ip:2.2.2.2").allowed()).isTrue();
    }

    /**
     * The bucket map used to retain one entry per client key forever, so a long
     * running instance leaked memory in proportion to the number of distinct
     * callers it had ever seen.
     */
    @Test
    void idleBucketsArePrunedSoTheMapStaysBounded() throws InterruptedException {
        InMemoryRateLimiter limiter = limiterWith(new AppProperties.Ratelimit(true, 100, 50, 1, List.of()));

        for (int i = 0; i < 2000; i++) {
            limiter.tryAcquire("ip:10.0." + (i / 256) + "." + (i % 256));
        }
        assertThat(limiter.trackedBuckets()).isGreaterThan(1024);

        // Let every bucket age past the 1s TTL, then poke the limiter once more.
        Thread.sleep(1100);
        limiter.tryAcquire("ip:203.0.113.9");

        assertThat(limiter.trackedBuckets())
                .as("buckets idle for longer than the TTL must be released")
                .isLessThanOrEqualTo(1);
    }

    private InMemoryRateLimiter limiterWith(AppProperties.Ratelimit ratelimit) {
        AppProperties props = new AppProperties(
                "http://localhost:8080",
                new AppProperties.Idgen("db", new AppProperties.Idgen.Kgs(1000, "kgs:counter")),
                new AppProperties.Shortcode(56_800_235_584L, 7),
                ratelimit,
                new AppProperties.Cache(
                        new AppProperties.Cache.L1(1000, 300),
                        new AppProperties.Cache.L2(3600, 60)),
                new AppProperties.Sharding(150, List.of("shard-0")),
                new AppProperties.Analytics("click-events", 3, (short) 1),
                new AppProperties.Bloom(1000, 0.01));
        return new InMemoryRateLimiter(props);
    }
}
