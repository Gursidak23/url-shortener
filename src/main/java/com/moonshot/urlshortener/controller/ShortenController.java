package com.moonshot.urlshortener.controller;

import java.time.Instant;
import java.util.List;

import com.moonshot.urlshortener.domain.UrlMapping;
import com.moonshot.urlshortener.dto.ShortenRequest;
import com.moonshot.urlshortener.dto.UpdateUrlRequest;
import com.moonshot.urlshortener.dto.ShortenResponse;
import com.moonshot.urlshortener.dto.UrlListItemResponse;
import com.moonshot.urlshortener.dto.UrlMetadataResponse;
import com.moonshot.urlshortener.exception.NotFoundException;
import com.moonshot.urlshortener.qr.QrCodeRenderer;
import com.moonshot.urlshortener.security.AccountPrincipal;
import com.moonshot.urlshortener.service.UrlService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/urls")
@Tag(name = "URLs", description = "Create and manage your short URLs (the admin sees everyone's)")
public class ShortenController {

    private final UrlService urlService;
    private final QrCodeRenderer qrCodeRenderer;

    public ShortenController(UrlService urlService, QrCodeRenderer qrCodeRenderer) {
        this.urlService = urlService;
        this.qrCodeRenderer = qrCodeRenderer;
    }

    @PostMapping
    @Operation(summary = "Create a short URL")
    public ResponseEntity<ShortenResponse> shorten(@Valid @RequestBody ShortenRequest request,
                                                   @AuthenticationPrincipal AccountPrincipal me) {
        UrlMapping mapping = urlService.shorten(request.url(), request.customAlias(), request.expiresAt(), me.getId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ShortenResponse.from(mapping, urlService.baseUrl()));
    }

    @GetMapping
    @Operation(summary = "List your most recent short URLs (newest first)")
    public List<UrlListItemResponse> list(@RequestParam(defaultValue = "50") int limit,
                                          @AuthenticationPrincipal AccountPrincipal me) {
        return urlService.listRecent(limit, me.viewer());
    }

    @GetMapping("/{shortCode}")
    @Operation(summary = "Get metadata for a short code")
    public UrlMetadataResponse metadata(@PathVariable String shortCode,
                                        @AuthenticationPrincipal AccountPrincipal me) {
        UrlMapping mapping = urlService.getMapping(shortCode, me.viewer())
                .orElseThrow(() -> new NotFoundException(shortCode));
        return UrlMetadataResponse.from(mapping, Instant.now(), urlService.baseUrl(), urlService.ownerName(mapping));
    }

    @PatchMapping("/{shortCode}")
    @Operation(summary = "Change a link's destination and/or expiry")
    public UrlMetadataResponse update(@PathVariable String shortCode,
                                      @Valid @RequestBody UpdateUrlRequest request,
                                      @AuthenticationPrincipal AccountPrincipal me) {
        UrlMapping mapping = urlService.update(
                shortCode, request.url(), request.expiresAt(), request.removeExpiry(), me.viewer());
        return UrlMetadataResponse.from(mapping, Instant.now(), urlService.baseUrl(), urlService.ownerName(mapping));
    }

    @DeleteMapping("/{shortCode}")
    @Operation(summary = "Delete a link and its click history")
    public ResponseEntity<Void> delete(@PathVariable String shortCode,
                                       @AuthenticationPrincipal AccountPrincipal me) {
        urlService.delete(shortCode, me.viewer());
        return ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/{shortCode}/qr", produces = "image/svg+xml")
    @Operation(summary = "QR code (SVG) encoding the short URL")
    public ResponseEntity<String> qr(@PathVariable String shortCode,
                                     @AuthenticationPrincipal AccountPrincipal me) {
        if (urlService.getMapping(shortCode, me.viewer()).isEmpty()) {
            throw new NotFoundException(shortCode);
        }
        String svg = qrCodeRenderer.svg(urlService.baseUrl() + "/" + shortCode);
        return ResponseEntity.ok()
                .contentType(MediaType.valueOf("image/svg+xml"))
                .cacheControl(CacheControl.noCache())
                .body(svg);
    }
}
