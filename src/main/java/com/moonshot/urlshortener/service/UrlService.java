package com.moonshot.urlshortener.service;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.moonshot.urlshortener.alias.AliasBloomFilter;
import com.moonshot.urlshortener.cache.UrlCacheService;
import com.moonshot.urlshortener.codec.Base62Codec;
import com.moonshot.urlshortener.config.AppProperties;
import com.moonshot.urlshortener.domain.UrlMapping;
import com.moonshot.urlshortener.domain.UrlStats;
import com.moonshot.urlshortener.dto.UrlListItemResponse;
import com.moonshot.urlshortener.exception.AliasAlreadyExistsException;
import com.moonshot.urlshortener.exception.InvalidUrlException;
import com.moonshot.urlshortener.exception.NotFoundException;
import com.moonshot.urlshortener.idgen.IdGenerator;
import com.moonshot.urlshortener.repository.ClickRecordRepository;
import com.moonshot.urlshortener.repository.UrlMappingRepository;
import com.moonshot.urlshortener.repository.UrlStatsRepository;
import com.moonshot.urlshortener.util.UrlValidator;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class UrlService {

    /** Codes that would collide with framework routes; never handed out as aliases. */
    private static final Set<String> RESERVED = Set.of(
            "api", "actuator", "swagger", "v3", "favicon", "health", "metrics", "prometheus", "error");

    private final UrlMappingRepository repository;
    private final IdGenerator idGenerator;
    private final AppProperties properties;
    private final UrlCacheService cache;
    private final AliasBloomFilter aliasBloomFilter;
    private final UrlStatsRepository statsRepository;
    private final ClickRecordRepository clickRepository;

    public UrlService(UrlMappingRepository repository, IdGenerator idGenerator,
                      AppProperties properties, UrlCacheService cache,
                      AliasBloomFilter aliasBloomFilter, UrlStatsRepository statsRepository,
                      ClickRecordRepository clickRepository) {
        this.repository = repository;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.cache = cache;
        this.aliasBloomFilter = aliasBloomFilter;
        this.statsRepository = statsRepository;
        this.clickRepository = clickRepository;
    }

    @Transactional
    public UrlMapping shorten(String url, String customAlias, Instant expiresAt) {
        if (!UrlValidator.isValid(url)) {
            throw new InvalidUrlException(url);
        }

        boolean custom = customAlias != null && !customAlias.isBlank();
        String code;
        if (custom) {
            String alias = customAlias.trim();
            if (RESERVED.contains(alias.toLowerCase())) {
                throw new AliasAlreadyExistsException(alias);
            }
            // Bloom filter shields the DB: a negative answer is definitive, so we
            // only run the existence query when the alias *might* already exist.
            if (aliasBloomFilter.mightContain(alias) && repository.existsByShortCode(alias)) {
                throw new AliasAlreadyExistsException(alias);
            }
            code = alias;
        } else {
            code = Base62Codec.encode(idGenerator.nextId());
        }

        UrlMapping mapping = new UrlMapping(code, url.trim(), Instant.now(), expiresAt, custom);
        UrlMapping saved;
        try {
            saved = repository.saveAndFlush(mapping);
        } catch (DataIntegrityViolationException ex) {
            // Concurrent insert won the unique short_code race (or a Bloom false negative).
            throw new AliasAlreadyExistsException(code);
        }
        // Publish to the shared caches only once the row is actually committed.
        // Doing it inline would let another thread (or another instance, via the
        // Redis L2) resolve a code whose insert is still uncommitted and may yet
        // roll back - a redirect to a link that never existed.
        afterCommit(() -> {
            aliasBloomFilter.add(code);
            // Warm the cache (also overwrites any negative entry from a prior 404 on this code).
            cache.put(code, saved);
        });
        return saved;
    }

    /**
     * Changes a link's destination and/or expiry. The short code never changes.
     * The shared caches are refreshed after commit; another instance's L1 entry
     * can still serve the previous destination until its TTL (app.cache.l1) runs out.
     */
    @Transactional
    public UrlMapping update(String shortCode, String url, Instant expiresAt, boolean removeExpiry) {
        UrlMapping mapping = repository.findByShortCode(shortCode)
                .orElseThrow(() -> new NotFoundException(shortCode));
        if (url != null) {
            if (!UrlValidator.isValid(url)) {
                throw new InvalidUrlException(url);
            }
            mapping.setLongUrl(url.trim());
        }
        if (removeExpiry) {
            mapping.setExpiresAt(null);
        } else if (expiresAt != null) {
            mapping.setExpiresAt(expiresAt);
        }
        UrlMapping saved = repository.saveAndFlush(mapping);
        afterCommit(() -> cache.put(shortCode, saved));
        return saved;
    }

    /**
     * Deletes a link together with its click total and click log, so a later
     * link reusing the code starts from zero. The caches are evicted after
     * commit; the Bloom filter keeps the code, which only costs one extra
     * existence query if the alias is requested again.
     */
    @Transactional
    public void delete(String shortCode) {
        UrlMapping mapping = repository.findByShortCode(shortCode)
                .orElseThrow(() -> new NotFoundException(shortCode));
        clickRepository.deleteByCode(shortCode);
        statsRepository.deleteById(shortCode);
        repository.delete(mapping);
        repository.flush();
        afterCommit(() -> cache.evict(shortCode));
    }

    /** Runs {@code action} after the current transaction commits, or immediately if there is none. */
    private void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    /**
     * Resolves a short code to its target URL for redirects, using the two-tier
     * cache (cache-aside) with negative caching to shield the DB from bogus codes.
     */
    @Transactional(readOnly = true)
    public Optional<String> resolveTargetUrl(String shortCode) {
        UrlCacheService.Lookup lookup = cache.get(shortCode);
        switch (lookup.status()) {
            case HIT:
                return Optional.of(lookup.longUrl());
            case NEGATIVE:
                return Optional.empty();
            case MISS:
            default:
                Optional<UrlMapping> mapping = repository.findByShortCode(shortCode)
                        .filter(m -> !m.isExpired(Instant.now()));
                if (mapping.isPresent()) {
                    cache.put(shortCode, mapping.get());
                    return Optional.of(mapping.get().getLongUrl());
                }
                cache.putNegative(shortCode);
                return Optional.empty();
        }
    }

    /** Returns the mapping regardless of expiry (used by the metadata endpoint). */
    @Transactional(readOnly = true)
    public Optional<UrlMapping> getMapping(String shortCode) {
        return repository.findByShortCode(shortCode);
    }

    /**
     * Returns the most recently created links (newest first) with their click
     * stats merged in - powers the dashboard UI's "recent links" table.
     */
    @Transactional(readOnly = true)
    public List<UrlListItemResponse> listRecent(int limit) {
        int capped = Math.min(Math.max(limit, 1), 200);
        Instant now = Instant.now();
        List<UrlMapping> mappings = repository
                .findAllByOrderByCreatedAtDesc(PageRequest.of(0, capped))
                .getContent();

        Map<String, UrlStats> statsByCode = new HashMap<>();
        for (UrlStats stats : statsRepository.findAllById(
                mappings.stream().map(UrlMapping::getShortCode).toList())) {
            statsByCode.put(stats.getShortCode(), stats);
        }

        String baseUrl = properties.baseUrl();
        return mappings.stream().map(mapping -> {
            UrlStats stats = statsByCode.get(mapping.getShortCode());
            return new UrlListItemResponse(
                    mapping.getShortCode(),
                    baseUrl + "/" + mapping.getShortCode(),
                    mapping.getLongUrl(),
                    mapping.isCustom(),
                    mapping.isExpired(now),
                    mapping.getCreatedAt(),
                    mapping.getExpiresAt(),
                    stats == null ? 0L : stats.getClickCount(),
                    stats == null ? null : stats.getLastAccessed());
        }).toList();
    }

    public String baseUrl() {
        return properties.baseUrl();
    }
}
