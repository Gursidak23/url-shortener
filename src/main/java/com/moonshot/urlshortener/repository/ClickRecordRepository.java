package com.moonshot.urlshortener.repository;

import java.time.Instant;
import java.util.List;

import com.moonshot.urlshortener.domain.ClickRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClickRecordRepository extends JpaRepository<ClickRecord, Long> {

    /** A (label, count) pair produced by the aggregate queries below. */
    interface Bucket {
        String getLabel();

        long getCount();
    }

    @Query(value = """
            SELECT to_char(clicked_at AT TIME ZONE 'UTC', 'YYYY-MM-DD') AS label, count(*) AS count
            FROM click_event
            WHERE short_code = :code AND clicked_at >= :since
            GROUP BY 1
            ORDER BY 1
            """, nativeQuery = true)
    List<Bucket> countPerDay(@Param("code") String code, @Param("since") Instant since);

    @Query(value = """
            SELECT coalesce(referrer_host, 'direct') AS label, count(*) AS count
            FROM click_event WHERE short_code = :code
            GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT 8
            """, nativeQuery = true)
    List<Bucket> topReferrers(@Param("code") String code);

    @Query(value = """
            SELECT device AS label, count(*) AS count
            FROM click_event WHERE short_code = :code
            GROUP BY 1 ORDER BY 2 DESC, 1
            """, nativeQuery = true)
    List<Bucket> devices(@Param("code") String code);

    @Query(value = """
            SELECT browser AS label, count(*) AS count
            FROM click_event WHERE short_code = :code
            GROUP BY 1 ORDER BY 2 DESC, 1
            """, nativeQuery = true)
    List<Bucket> browsers(@Param("code") String code);

    long countByShortCode(String shortCode);

    @Modifying
    @Query("delete from ClickRecord c where c.shortCode = :code")
    int deleteByCode(@Param("code") String code);

    /** Same contract as {@link UrlStatsRepository#deleteStatsForExpired}: must run before the mappings go. */
    @Modifying
    @Query(value = """
            DELETE FROM click_event c
            WHERE EXISTS (
                SELECT 1 FROM url_mapping m
                WHERE m.short_code = c.short_code
                  AND m.expires_at IS NOT NULL
                  AND m.expires_at < :now)
            """, nativeQuery = true)
    int deleteForExpired(@Param("now") Instant now);
}
