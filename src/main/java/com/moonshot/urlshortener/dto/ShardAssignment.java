package com.moonshot.urlshortener.dto;

public record ShardAssignment(
        String shortCode,
        String shard) {
}
