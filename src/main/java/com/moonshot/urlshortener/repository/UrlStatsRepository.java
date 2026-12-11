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

    /**
     * Removes the stats rows belonging to short codes that have expired, so a
     * later link reusing that code cannot inherit the old click count and the
     * table does not grow without bound. Kept here (rather than as a FK with
     * ON DELETE CASCADE) so an in-flight click event arriving after the mapping
     * is gone still upserts harmlessly instead of failing on a constraint.
     */
    @Modifying
    @Query(value = """
            DELETE FROM url_stats s
            WHERE EXISTS (
                SELECT 1 FROM url_mapping m
                WHERE m.short_code = s.short_code
                  AND m.expires_at IS NOT NULL
                  AND m.expires_at < :now)
            """, nativeQuery = true)
    int deleteStatsForExpired(@Param("now") Instant now);
}
