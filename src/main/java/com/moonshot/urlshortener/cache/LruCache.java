package com.moonshot.urlshortener.cache;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A small, thread-safe LRU cache built on an access-ordered {@link LinkedHashMap}.
 *
 * <p>This is the "show I understand the data structure" component: a hashmap for
 * O(1) lookup combined with a doubly-linked list (maintained by LinkedHashMap)
 * for O(1) recency tracking and eviction. In production the service uses Caffeine
 * (lock-free reads, size + time eviction) as its L1 - see {@link UrlCacheService} -
 * but this class documents the underlying mechanism and is fully unit tested.
 */
public class LruCache<K, V> {

    private final int capacity;
    private final LinkedHashMap<K, V> map;

    public LruCache(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be > 0");
        }
        this.capacity = capacity;
        this.map = new LinkedHashMap<>(Math.max(16, capacity), 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > LruCache.this.capacity;
            }
        };
    }

    public synchronized V get(K key) {
        return map.get(key);
    }

    public synchronized void put(K key, V value) {
        map.put(key, value);
    }

    public synchronized boolean containsKey(K key) {
        return map.containsKey(key);
    }

    public synchronized int size() {
        return map.size();
    }

    public synchronized void clear() {
        map.clear();
    }
}
