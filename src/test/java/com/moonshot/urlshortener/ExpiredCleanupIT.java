package com.moonshot.urlshortener;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.moonshot.urlshortener.domain.UrlMapping;
import com.moonshot.urlshortener.repository.UrlMappingRepository;
import com.moonshot.urlshortener.repository.UrlStatsRepository;
import com.moonshot.urlshortener.service.AnalyticsService;
import com.moonshot.urlshortener.service.ExpiredUrlCleanup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Regression guard for orphaned analytics rows: the expiry sweep used to delete
 * {@code url_mapping} rows while leaving their {@code url_stats} counterparts
 * behind, so the table grew without bound and a later link reusing the same
 * short code inherited the dead link's click count.
 *
 * <p>Runs on the default no-Docker {@code local} profile (embedded PostgreSQL).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ExpiredCleanupIT {

    @Autowired
    UrlMappingRepository mappingRepository;
    @Autowired
    UrlStatsRepository statsRepository;
    @Autowired
    AnalyticsService analyticsService;
    @Autowired
    ExpiredUrlCleanup cleanup;

    @Test
    void sweepRemovesStatsAlongWithTheExpiredMapping() {
        Instant now = Instant.now();
        String expiredCode = "sweepgone";
        String liveCode = "sweepkeep";

        mappingRepository.save(new UrlMapping(
                expiredCode, "https://example.com/gone", now.minus(2, ChronoUnit.HOURS),
                now.minus(1, ChronoUnit.HOURS), true));
        mappingRepository.save(new UrlMapping(
                liveCode, "https://example.com/keep", now, now.plus(1, ChronoUnit.HOURS), true));

        analyticsService.recordClick(expiredCode, now);
        analyticsService.recordClick(liveCode, now);
        assertThat(statsRepository.findById(expiredCode)).isPresent();

        cleanup.purgeExpired();

        assertThat(mappingRepository.findByShortCode(expiredCode)).isEmpty();
        assertThat(statsRepository.findById(expiredCode))
                .as("stats for an expired code must not outlive its mapping")
                .isEmpty();

        // The unexpired link and its counter are untouched.
        assertThat(mappingRepository.findByShortCode(liveCode)).isPresent();
        assertThat(statsRepository.findById(liveCode)).isPresent();
    }

    @Test
    void reusedCodeDoesNotInheritAdeadLinksClickCount() {
        Instant now = Instant.now();
        String code = "recycled";

        mappingRepository.save(new UrlMapping(
                code, "https://example.com/first", now.minus(2, ChronoUnit.HOURS),
                now.minus(1, ChronoUnit.HOURS), true));
        analyticsService.recordClick(code, now);
        analyticsService.recordClick(code, now);
        assertThat(statsRepository.findById(code).orElseThrow().getClickCount()).isEqualTo(2L);

        cleanup.purgeExpired();

        // Mint a brand new link on the freed-up code; it must start from zero.
        mappingRepository.save(new UrlMapping(code, "https://example.com/second", now, null, true));
        assertThat(statsRepository.findById(code)).isEmpty();
    }
}
