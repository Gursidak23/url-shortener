package com.moonshot.urlshortener.controller;

import java.util.List;

import com.moonshot.urlshortener.dto.ShardAssignment;
import com.moonshot.urlshortener.sharding.ShardRouter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin", description = "Operational/diagnostic endpoints")
public class AdminController {

    private final ShardRouter shardRouter;

    public AdminController(ShardRouter shardRouter) {
        this.shardRouter = shardRouter;
    }

    @GetMapping("/shards")
    @Operation(summary = "List configured shards")
    public List<String> shards() {
        return shardRouter.shards();
    }

    @GetMapping("/shard/{shortCode}")
    @Operation(summary = "Show which shard a short code maps to (consistent hashing)")
    public ShardAssignment shardFor(@PathVariable String shortCode) {
        return new ShardAssignment(shortCode, shardRouter.shardFor(shortCode));
    }
}
