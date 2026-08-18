package com.moonshot.urlshortener.controller;

import java.net.URI;
import java.time.Instant;

import com.moonshot.urlshortener.analytics.ClickEvent;
import com.moonshot.urlshortener.analytics.ClickPublisher;
import com.moonshot.urlshortener.exception.NotFoundException;
import com.moonshot.urlshortener.service.UrlService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Redirect", description = "Resolve a short code to its target URL")
public class RedirectController {

    private final UrlService urlService;
    private final ClickPublisher clickPublisher;

    public RedirectController(UrlService urlService, ClickPublisher clickPublisher) {
        this.urlService = urlService;
        this.clickPublisher = clickPublisher;
    }

    /**
     * Resolves a short code and issues a 302 redirect. The path is constrained
     * to base62 single-segment values so it never shadows /api, /actuator,
     * /swagger-ui, etc. We use 302 (not 301) so every click reaches the service
     * and can be recorded for analytics (published asynchronously to Kafka).
     */
    @GetMapping("/{shortCode:[0-9A-Za-z]{1,16}}")
    @Operation(summary = "Redirect to the original URL (302)")
    public ResponseEntity<Void> redirect(@PathVariable String shortCode, HttpServletRequest request) {
        String target = urlService.resolveTargetUrl(shortCode)
                .orElseThrow(() -> new NotFoundException(shortCode));

        clickPublisher.publish(new ClickEvent(
                shortCode,
                Instant.now().toEpochMilli(),
                request.getHeader("User-Agent"),
                request.getHeader("Referer"),
                clientIp(request)));

        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(target))
                .build();
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
