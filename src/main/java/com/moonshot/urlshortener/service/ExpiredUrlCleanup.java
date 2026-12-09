package com.moonshot.urlshortener.service;

import java.time.Instant;

import com.moonshot.urlshortener.repository.ClickRecordRepository;
import com.moonshot.urlshortener.repository.UrlMappingRepository;
import com.moonshot.urlshortener.repository.UrlStatsRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Background sweep that deletes expired URLs. Expiry is also enforced lazily on
 * the read path (resolve/cache), so this sweep is purely about reclaiming space;
 * its cadence can be relaxed without affecting correctness.
 */
@Component
public class ExpiredUrlCleanup {

    private static final Logger log = LoggerFactory.getLogger(ExpiredUrlCleanup.class);

    private final UrlMappingRepository repository;
    private final UrlStatsRepository statsRepository;
    private final ClickRecordRepository clickRepository;

    public ExpiredUrlCleanup(UrlMappingRepository repository, UrlStatsRepository statsRepository,
                             ClickRecordRepository clickRepository) {
        this.repository = repository;
        this.statsRepository = statsRepository;
        this.clickRepository = clickRepository;
    }

    @Scheduled(
            fixedDelayString = "${app.cleanup.fixed-delay-ms:3600000}",
            initialDelayString = "${app.cleanup.initial-delay-ms:60000}")
    @Transactional
    public void purgeExpired() {
        Instant now = Instant.now();
        // Order matters: the stats sweep joins back to url_mapping to find the
        // expired codes, so it has to run before those rows are deleted. Both
        // statements share one transaction, so stats and mappings never diverge.
        int statsRemoved = statsRepository.deleteStatsForExpired(now);
        clickRepository.deleteForExpired(now);
        int removed = repository.deleteExpired(now);
        if (removed > 0 || statsRemoved > 0) {
            log.info("Expired URL cleanup removed {} mappings and {} stats rows", removed, statsRemoved);
        }
    }
}
