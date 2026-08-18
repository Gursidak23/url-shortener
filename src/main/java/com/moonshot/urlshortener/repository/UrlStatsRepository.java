package com.moonshot.urlshortener.repository;

import java.time.Instant;

import com.moonshot.urlshortener.domain.UrlStats;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UrlStatsRepository extends JpaRepository<UrlStats, String> {

    /**
     * Atomic upsert that increments the click counter. Runs as a single
     * {@code INSERT ... ON CONFLICT DO UPDATE}, so concurrent consumers can't
     * lose updates.
     */
    @Modifying
    @Query(value = """
            INSERT INTO url_stats (short_code, click_count, last_accessed)
            VALUES (:code, 1, :ts)
            ON CONFLICT (short_code)
            DO UPDATE SET click_count = url_stats.click_count + 1,
                          last_accessed = :ts
            """, nativeQuery = true)
    void incrementClick(@Param("code") String code, @Param("ts") Instant ts);
}
