package com.moonshot.urlshortener.support;

import java.util.List;

import com.moonshot.urlshortener.config.AppProperties;

/** Builds an {@link AppProperties} instance with sensible defaults for unit tests. */
public final class TestProps {

    private TestProps() {
    }

    public static AppProperties defaults() {
        return withAnalytics(new AppProperties.Analytics("click-events", 3, (short) 1));
    }

    public static AppProperties withAnalytics(AppProperties.Analytics analytics) {
        return build(analytics, new AppProperties.Ratelimit(true, 100, 50, 120, List.of()));
    }

    public static AppProperties withRatelimit(AppProperties.Ratelimit ratelimit) {
        return build(new AppProperties.Analytics("click-events", 3, (short) 1), ratelimit);
    }

    private static AppProperties build(AppProperties.Analytics analytics, AppProperties.Ratelimit ratelimit) {
        return new AppProperties(
                "http://localhost:8080",
                new AppProperties.Idgen("db", new AppProperties.Idgen.Kgs(1000, "kgs:counter")),
                new AppProperties.Shortcode(56_800_235_584L, 7),
                ratelimit,
                new AppProperties.Cache(
                        new AppProperties.Cache.L1(1000, 300),
                        new AppProperties.Cache.L2(3600, 60)),
                new AppProperties.Sharding(150, List.of("shard-0", "shard-1", "shard-2")),
                analytics,
                new AppProperties.Bloom(1000, 0.01));
    }
}
