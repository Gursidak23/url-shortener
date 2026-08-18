package com.moonshot.urlshortener.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class LruCacheTest {

    @Test
    void evictsLeastRecentlyUsedEntry() {
        LruCache<Integer, String> cache = new LruCache<>(2);
        cache.put(1, "a");
        cache.put(2, "b");

        // Touch key 1 so key 2 becomes the least-recently-used.
        assertThat(cache.get(1)).isEqualTo("a");

        cache.put(3, "c"); // should evict key 2

        assertThat(cache.containsKey(1)).isTrue();
        assertThat(cache.containsKey(3)).isTrue();
        assertThat(cache.containsKey(2)).isFalse();
        assertThat(cache.size()).isEqualTo(2);
    }

    @Test
    void neverExceedsCapacity() {
        LruCache<Integer, Integer> cache = new LruCache<>(3);
        for (int i = 0; i < 100; i++) {
            cache.put(i, i);
            assertThat(cache.size()).isLessThanOrEqualTo(3);
        }
        assertThat(cache.size()).isEqualTo(3);
    }

    @Test
    void rejectsNonPositiveCapacity() {
        assertThatThrownBy(() -> new LruCache<>(0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
