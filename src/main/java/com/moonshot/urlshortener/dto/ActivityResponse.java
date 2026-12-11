package com.moonshot.urlshortener.dto;

import java.time.Instant;
import java.util.List;

/**
 * Click activity for one short code.
 *
 * @param totalClicks    authoritative running total (from url_stats)
 * @param trackedClicks  clicks present in the per-click log; lower than
 *                       {@code totalClicks} for clicks recorded before the log existed
 * @param daily          one entry per UTC day for the last {@code days} days, oldest first, zero-filled
 */
public record ActivityResponse(
        String shortCode,
        long totalClicks,
        long trackedClicks,
        Instant lastAccessed,
        int days,
        List<Count> daily,
        List<Count> referrers,
        List<Count> devices,
        List<Count> browsers) {

    public record Count(String label, long count) {
    }
}
