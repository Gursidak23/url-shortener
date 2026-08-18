package com.moonshot.urlshortener.sharding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ConsistentHashRingTest {

    @Test
    void mappingIsStableForSameKey() {
        ConsistentHashRing ring = new ConsistentHashRing(100, List.of("shard-0", "shard-1", "shard-2"));
        String node = ring.getNode("aB3xZ9");
        for (int i = 0; i < 100; i++) {
            assertThat(ring.getNode("aB3xZ9")).isEqualTo(node);
        }
    }

    @Test
    void distributesKeysAcrossAllNodesReasonablyEvenly() {
        List<String> nodes = List.of("shard-0", "shard-1", "shard-2");
        ConsistentHashRing ring = new ConsistentHashRing(200, nodes);

        Map<String, Integer> counts = new HashMap<>();
        int keys = 30_000;
        for (int i = 0; i < keys; i++) {
            counts.merge(ring.getNode("code-" + i), 1, Integer::sum);
        }

        double ideal = (double) keys / nodes.size();
        assertThat(counts.keySet()).containsExactlyInAnyOrderElementsOf(nodes);
        // Each shard should be within +/-30% of an even split with 200 vnodes.
        counts.values().forEach(c ->
                assertThat(c).isBetween((int) (ideal * 0.7), (int) (ideal * 1.3)));
    }

    @Test
    void removingNodeOnlyMovesKeysOwnedByThatNode() {
        ConsistentHashRing ring = new ConsistentHashRing(200, List.of("a", "b", "c", "d"));

        int keys = 20_000;
        Map<Integer, String> before = new HashMap<>();
        for (int i = 0; i < keys; i++) {
            before.put(i, ring.getNode("k-" + i));
        }

        ring.removeNode("d");

        for (int i = 0; i < keys; i++) {
            String original = before.get(i);
            String now = ring.getNode("k-" + i);
            if (!"d".equals(original)) {
                // Keys not on the removed node must keep their assignment.
                assertThat(now).isEqualTo(original);
            } else {
                // Keys from the removed node move to a surviving node.
                assertThat(now).isIn("a", "b", "c");
            }
        }
    }
}
