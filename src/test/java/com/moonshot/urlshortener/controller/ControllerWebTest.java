package com.moonshot.urlshortener.controller;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.moonshot.urlshortener.service.UrlService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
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

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        when(urlService.baseUrl()).thenReturn("http://localhost:8080");

        ObjectMapper objectMapper = JsonMapper.builder().addModule(new JavaTimeModule()).build();
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mvc = MockMvcBuilders
                .standaloneSetup(
                        new ShortenController(urlService),
                        new RedirectController(urlService, clickPublisher))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .setValidator(validator)
                .build();
    }

    @Test
    void createReturns201WithShortUrl() throws Exception {
        UrlMapping mapping = new UrlMapping("1000000", "https://example.com", Instant.now(), null, false);
        when(urlService.shorten(eq("https://example.com"), isNull(), isNull())).thenReturn(mapping);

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
}
