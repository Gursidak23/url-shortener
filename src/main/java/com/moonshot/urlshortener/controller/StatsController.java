package com.moonshot.urlshortener.controller;

import com.moonshot.urlshortener.dto.ActivityResponse;
import com.moonshot.urlshortener.dto.StatsResponse;
import com.moonshot.urlshortener.exception.NotFoundException;
import com.moonshot.urlshortener.security.AccountPrincipal;
import com.moonshot.urlshortener.service.AnalyticsService;
import com.moonshot.urlshortener.service.UrlService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stats")
@Tag(name = "Analytics", description = "Per-code click analytics")
public class StatsController {

    private final AnalyticsService analyticsService;
    private final UrlService urlService;

    public StatsController(AnalyticsService analyticsService, UrlService urlService) {
        this.analyticsService = analyticsService;
        this.urlService = urlService;
    }

    @GetMapping("/{shortCode}")
    @Operation(summary = "Get click analytics for a short code")
    public StatsResponse stats(@PathVariable String shortCode, @AuthenticationPrincipal AccountPrincipal me) {
        if (urlService.getMapping(shortCode, me.viewer()).isEmpty()) {
            throw new NotFoundException(shortCode);
        }
        return analyticsService.getStats(shortCode);
    }

    @GetMapping("/{shortCode}/activity")
    @Operation(summary = "Daily clicks plus referrer, device and browser breakdowns")
    public ActivityResponse activity(@PathVariable String shortCode,
                                     @RequestParam(defaultValue = "30") int days,
                                     @AuthenticationPrincipal AccountPrincipal me) {
        if (urlService.getMapping(shortCode, me.viewer()).isEmpty()) {
            throw new NotFoundException(shortCode);
        }
        return analyticsService.getActivity(shortCode, days);
    }
}
