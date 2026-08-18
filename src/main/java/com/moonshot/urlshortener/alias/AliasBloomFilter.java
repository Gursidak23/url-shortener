package com.moonshot.urlshortener.alias;

import java.nio.charset.StandardCharsets;

import com.google.common.hash.BloomFilter;
import com.google.common.hash.Funnels;
import com.moonshot.urlshortener.config.AppProperties;
import com.moonshot.urlshortener.domain.UrlMapping;
import com.moonshot.urlshortener.repository.UrlMappingRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Probabilistic membership filter over existing short codes.
 *
 * <p>Custom-alias creation first asks the Bloom filter "have we maybe seen this
 * code?". A {@code false} answer is definitive (no false negatives), so we can
 * skip the database existence query entirely for the common case of a brand-new
 * alias. A {@code true} answer might be a false positive, so we confirm with the
 * DB. The unique constraint on {@code short_code} remains the source of truth, so
 * the filter is a pure optimisation and never compromises correctness.
 */
@Component
public class AliasBloomFilter {

    private static final Logger log = LoggerFactory.getLogger(AliasBloomFilter.class);

    private final BloomFilter<CharSequence> filter;
    private final UrlMappingRepository repository;

    public AliasBloomFilter(AppProperties properties, UrlMappingRepository repository) {
        this.repository = repository;
        this.filter = BloomFilter.create(
                Funnels.stringFunnel(StandardCharsets.UTF_8),
                properties.bloom().expectedInsertions(),
                properties.bloom().falsePositiveRate());
    }

    @PostConstruct
    void warmUp() {
        long count = 0;
        // Demo-scale warmup. For very large datasets, stream codes in pages
        // (e.g. a projection + Slice) rather than loading entities.
        for (UrlMapping mapping : repository.findAll()) {
            filter.put(mapping.getShortCode());
            count++;
        }
        log.info("AliasBloomFilter warmed with {} existing short codes", count);
    }

    public boolean mightContain(String code) {
        return filter.mightContain(code);
    }

    public void add(String code) {
        filter.put(code);
    }
}
