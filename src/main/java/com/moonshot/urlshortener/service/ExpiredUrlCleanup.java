package com.moonshot.urlshortener.service;

import java.time.Instant;

import com.moonshot.urlshortener.repository.UrlMappingRepository;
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

    public ExpiredUrlCleanup(UrlMappingRepository repository) {
        this.repository = repository;
    }

    @Scheduled(
            fixedDelayString = "${app.cleanup.fixed-delay-ms:3600000}",
            initialDelayString = "${app.cleanup.initial-delay-ms:60000}")
    @Transactional
    public void purgeExpired() {
        int removed = repository.deleteExpired(Instant.now());
        if (removed > 0) {
            log.info("Expired URL cleanup removed {} rows", removed);
        }
    }
}
