package com.moonshot.urlshortener.controller;

import java.time.Instant;
import java.util.List;

import com.moonshot.urlshortener.domain.UrlMapping;
import com.moonshot.urlshortener.dto.ShortenRequest;
import com.moonshot.urlshortener.dto.ShortenResponse;
import com.moonshot.urlshortener.dto.UrlListItemResponse;
import com.moonshot.urlshortener.dto.UrlMetadataResponse;
import com.moonshot.urlshortener.exception.NotFoundException;
import com.moonshot.urlshortener.service.UrlService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/urls")
@Tag(name = "URLs", description = "Create and inspect short URLs")
public class ShortenController {

    private final UrlService urlService;

    public ShortenController(UrlService urlService) {
        this.urlService = urlService;
    }

    @PostMapping
    @Operation(summary = "Create a short URL")
    public ResponseEntity<ShortenResponse> shorten(@Valid @RequestBody ShortenRequest request) {
        UrlMapping mapping = urlService.shorten(request.url(), request.customAlias(), request.expiresAt());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ShortenResponse.from(mapping, urlService.baseUrl()));
    }

    @GetMapping
    @Operation(summary = "List recently created short URLs (newest first)")
    public List<UrlListItemResponse> list(@RequestParam(defaultValue = "50") int limit) {
        return urlService.listRecent(limit);
    }

    @GetMapping("/{shortCode}")
    @Operation(summary = "Get metadata for a short code")
    public UrlMetadataResponse metadata(@PathVariable String shortCode) {
        UrlMapping mapping = urlService.getMapping(shortCode)
                .orElseThrow(() -> new NotFoundException(shortCode));
        return UrlMetadataResponse.from(mapping, Instant.now());
    }
}
