package com.moonshot.urlshortener.service;

import java.time.Instant;

import com.moonshot.urlshortener.dto.StatsResponse;
import com.moonshot.urlshortener.repository.UrlStatsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnalyticsService {

    private final UrlStatsRepository repository;

    public AnalyticsService(UrlStatsRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void recordClick(String shortCode, Instant timestamp) {
        repository.incrementClick(shortCode, timestamp);
    }

    @Transactional(readOnly = true)
    public StatsResponse getStats(String shortCode) {
        return repository.findById(shortCode)
                .map(s -> new StatsResponse(s.getShortCode(), s.getClickCount(), s.getLastAccessed()))
                .orElse(new StatsResponse(shortCode, 0L, null));
    }
}
