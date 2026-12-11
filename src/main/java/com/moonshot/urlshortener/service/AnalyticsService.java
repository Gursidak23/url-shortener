package com.moonshot.urlshortener.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.moonshot.urlshortener.analytics.ClickEvent;
import com.moonshot.urlshortener.domain.ClickRecord;
import com.moonshot.urlshortener.dto.ActivityResponse;
import com.moonshot.urlshortener.dto.StatsResponse;
import com.moonshot.urlshortener.repository.ClickRecordRepository;
import com.moonshot.urlshortener.repository.UrlStatsRepository;
import com.moonshot.urlshortener.util.ClickClassifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnalyticsService {

    static final int MAX_DAYS = 90;

    private final UrlStatsRepository repository;
    private final ClickRecordRepository clickRepository;

    public AnalyticsService(UrlStatsRepository repository, ClickRecordRepository clickRepository) {
        this.repository = repository;
        this.clickRepository = clickRepository;
    }

    /** Counter-only path, kept for callers that have no request context. */
    @Transactional
    public void recordClick(String shortCode, Instant timestamp) {
        repository.incrementClick(shortCode, timestamp);
    }

    /** Increments the running total and appends the classified click to the per-click log. */
    @Transactional
    public void recordClick(ClickEvent event) {
        Instant at = Instant.ofEpochMilli(event.timestampMillis());
        repository.incrementClick(event.shortCode(), at);
        clickRepository.save(new ClickRecord(
                event.shortCode(),
                at,
                ClickClassifier.referrerHost(event.referer()),
                ClickClassifier.device(event.userAgent()),
                ClickClassifier.browser(event.userAgent())));
    }

    @Transactional(readOnly = true)
    public StatsResponse getStats(String shortCode) {
        return repository.findById(shortCode)
                .map(s -> new StatsResponse(s.getShortCode(), s.getClickCount(), s.getLastAccessed()))
                .orElse(new StatsResponse(shortCode, 0L, null));
    }

    @Transactional(readOnly = true)
    public ActivityResponse getActivity(String shortCode, int requestedDays) {
        int days = Math.min(Math.max(requestedDays, 1), MAX_DAYS);
        StatsResponse stats = getStats(shortCode);

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate first = today.minusDays(days - 1L);
        Map<String, Long> perDay = new HashMap<>();
        for (ClickRecordRepository.Bucket b :
                clickRepository.countPerDay(shortCode, first.atStartOfDay(ZoneOffset.UTC).toInstant())) {
            perDay.put(b.getLabel(), b.getCount());
        }
        List<ActivityResponse.Count> daily = first.datesUntil(today.plusDays(1))
                .map(d -> new ActivityResponse.Count(d.toString(), perDay.getOrDefault(d.toString(), 0L)))
                .toList();

        return new ActivityResponse(
                shortCode,
                stats.clickCount(),
                clickRepository.countByShortCode(shortCode),
                stats.lastAccessed(),
                days,
                daily,
                toCounts(clickRepository.topReferrers(shortCode)),
                toCounts(clickRepository.devices(shortCode)),
                toCounts(clickRepository.browsers(shortCode)));
    }

    private static List<ActivityResponse.Count> toCounts(List<ClickRecordRepository.Bucket> buckets) {
        return buckets.stream().map(b -> new ActivityResponse.Count(b.getLabel(), b.getCount())).toList();
    }
}
