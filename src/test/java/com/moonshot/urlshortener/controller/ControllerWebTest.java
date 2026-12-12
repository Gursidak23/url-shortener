package com.moonshot.urlshortener.controller;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Optional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.moonshot.urlshortener.analytics.ClickPublisher;
import com.moonshot.urlshortener.domain.UrlMapping;
import com.moonshot.urlshortener.exception.GlobalExceptionHandler;
import com.moonshot.urlshortener.exception.NotFoundException;
import com.moonshot.urlshortener.qr.QrCodeRenderer;
import com.moonshot.urlshortener.security.AccountPrincipal;
import com.moonshot.urlshortener.security.Viewer;
import com.moonshot.urlshortener.service.UrlService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * Standalone MockMvc tests for the HTTP layer. No Spring context, DB, Redis or
 * Kafka required - the service is mocked - so this verifies routing, request
 * validation, JSON serialization, error mapping and the 302 redirect contract
 * without Docker.
 */
class ControllerWebTest {

    private final UrlService urlService = mock(UrlService.class);
    private final ClickPublisher clickPublisher = mock(ClickPublisher.class);

    /** The signed-in account for every request: a regular (non-admin) user. */
    private final AccountPrincipal alice = new AccountPrincipal(7L, "alice", null, false);
    private final Viewer aliceView = alice.viewer();

    private MockMvc mvc;

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(alice, null, alice.getAuthorities()));
        when(urlService.baseUrl()).thenReturn("http://localhost:8080");

        ObjectMapper objectMapper = JsonMapper.builder().addModule(new JavaTimeModule()).build();
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mvc = MockMvcBuilders
                .standaloneSetup(
                        new ShortenController(urlService, new QrCodeRenderer()),
                        new RedirectController(urlService, clickPublisher))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new StringHttpMessageConverter(), new MappingJackson2HttpMessageConverter(objectMapper))
                .setValidator(validator)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @Test
    void createReturns201WithShortUrl() throws Exception {
        UrlMapping mapping = new UrlMapping("1000000", "https://example.com", Instant.now(), null, false);
        when(urlService.shorten(eq("https://example.com"), isNull(), isNull(), eq(7L))).thenReturn(mapping);

        mvc.perform(post("/api/v1/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shortCode").value("1000000"))
                .andExpect(jsonPath("$.shortUrl").value("http://localhost:8080/1000000"));
    }

    @Test
    void blankUrlReturns400() throws Exception {
        mvc.perform(post("/api/v1/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void redirectReturns302WithLocation() throws Exception {
        when(urlService.resolveTargetUrl("1000000")).thenReturn(Optional.of("https://example.com"));

        mvc.perform(get("/1000000"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://example.com"));
    }

    @Test
    void redirectUnknownReturns404() throws Exception {
        when(urlService.resolveTargetUrl("missing9")).thenReturn(Optional.empty());

        mvc.perform(get("/missing9"))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteReturns204() throws Exception {
        mvc.perform(delete("/api/v1/urls/1000000")).andExpect(status().isNoContent());
        verify(urlService).delete("1000000", aliceView);
    }

    @Test
    void deleteUnknownCodeReturns404() throws Exception {
        doThrow(new NotFoundException("nope")).when(urlService).delete("nope", aliceView);
        mvc.perform(delete("/api/v1/urls/nope")).andExpect(status().isNotFound());
    }

    @Test
    void patchUpdatesDestination() throws Exception {
        UrlMapping mapping = new UrlMapping("1000000", "https://changed.example", Instant.now(), null, false);
        when(urlService.update(eq("1000000"), eq("https://changed.example"), isNull(), anyBoolean(), eq(aliceView)))
                .thenReturn(mapping);

        mvc.perform(patch("/api/v1/urls/1000000")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://changed.example\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.longUrl").value("https://changed.example"));
    }

    @Test
    void patchRejectsPastExpiry() throws Exception {
        mvc.perform(patch("/api/v1/urls/1000000")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresAt\":\"2001-01-01T00:00:00Z\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void qrReturnsSvgForKnownCode() throws Exception {
        UrlMapping mapping = new UrlMapping("1000000", "https://example.com", Instant.now(), null, false);
        when(urlService.getMapping("1000000", aliceView)).thenReturn(Optional.of(mapping));

        mvc.perform(get("/api/v1/urls/1000000/qr"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("image/svg+xml")))
                .andExpect(content().string(org.hamcrest.Matchers.startsWith("<svg")));
    }

    @Test
    void qrForUnknownCodeReturns404() throws Exception {
        when(urlService.getMapping("nope", aliceView)).thenReturn(Optional.empty());
        mvc.perform(get("/api/v1/urls/nope/qr")).andExpect(status().isNotFound());
    }
}
