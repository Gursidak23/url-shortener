package com.moonshot.urlshortener.sharding;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import com.google.common.hash.HashFunction;
import com.google.common.hash.Hashing;

/**
 * Consistent hashing ring with virtual nodes.
 *
 * <p>Each physical node is placed at {@code virtualNodes} positions around a
 * 64-bit ring (hashed with murmur3). A key maps to the first node clockwise of
 * its hash. Adding or removing a node only remaps the keys in the arcs owned by
 * that node - roughly {@code 1/N} of keys - instead of reshuffling everything
 * (which is what {@code hash(key) % N} would do). Virtual nodes smooth the load
 * distribution across physical nodes.
 *
 * <p>This is the data structure behind the sharding strategy: short codes are
 * partitioned across DB/cache shards by {@link #getNode(String)}.
 */
public class ConsistentHashRing {

    private static final HashFunction HASH = Hashing.murmur3_128();

    private final int virtualNodes;
    private final SortedMap<Long, String> ring = new TreeMap<>();
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    public ConsistentHashRing(int virtualNodes, Collection<String> nodes) {
        if (virtualNodes <= 0) {
            throw new IllegalArgumentException("virtualNodes must be > 0");
        }
        this.virtualNodes = virtualNodes;
        if (nodes != null) {
            nodes.forEach(this::addNode);
        }
    }

    public void addNode(String node) {
        lock.writeLock().lock();
        try {
            for (int i = 0; i < virtualNodes; i++) {
                ring.put(hash(node + "#" + i), node);
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void removeNode(String node) {
        lock.writeLock().lock();
        try {
            for (int i = 0; i < virtualNodes; i++) {
                ring.remove(hash(node + "#" + i));
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public String getNode(String key) {
        lock.readLock().lock();
        try {
            if (ring.isEmpty()) {
                return null;
            }
            long h = hash(key);
            SortedMap<Long, String> tail = ring.tailMap(h);
            Long target = tail.isEmpty() ? ring.firstKey() : tail.firstKey();
            return ring.get(target);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Number of points on the ring (physical nodes times virtual nodes). */
    public int points() {
        lock.readLock().lock();
        try {
            return ring.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    private long hash(String value) {
        return HASH.hashString(value, StandardCharsets.UTF_8).asLong();
    }
}
