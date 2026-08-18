package com.moonshot.urlshortener.sharding;

import java.util.List;

import com.moonshot.urlshortener.config.AppProperties;
import org.springframework.stereotype.Component;

/**
 * Maps a short code to the shard that owns it, using a {@link ConsistentHashRing}
 * built from the configured shard names. In this reference implementation all
 * data lives in one Postgres instance; the router demonstrates exactly how reads
 * and writes would be partitioned once the data tier is split (see DESIGN.md).
 */
@Component
public class ShardRouter {

    private final ConsistentHashRing ring;
    private final List<String> shards;

    public ShardRouter(AppProperties properties) {
        this.shards = properties.sharding().shards();
        this.ring = new ConsistentHashRing(properties.sharding().virtualNodes(), shards);
    }

    public String shardFor(String shortCode) {
        return ring.getNode(shortCode);
    }

    public List<String> shards() {
        return shards;
    }
}
