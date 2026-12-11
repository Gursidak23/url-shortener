package com.moonshot.urlshortener.ratelimit;

import java.io.IOException;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonshot.urlshortener.config.AppProperties;
import com.moonshot.urlshortener.dto.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Applies the {@link RedisRateLimiter} to API and redirect traffic. Identifies
 * the caller by {@code X-API-Key} when present, otherwise by client IP
 * (honouring {@code X-Forwarded-For} for deployments behind a proxy). Adds the
 * standard {@code X-RateLimit-*} headers and returns 429 with {@code Retry-After}
 * when the bucket is empty.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter limiter;
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final Set<String> apiKeys;

    public RateLimitFilter(RateLimiter limiter, ObjectMapper objectMapper, AppProperties properties) {
        this.limiter = limiter;
        this.objectMapper = objectMapper;
        this.enabled = properties.ratelimit().enabled();
        this.apiKeys = Set.copyOf(properties.ratelimit().apiKeys());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!enabled) {
            return true;
        }
        String path = request.getRequestURI();
        return path.startsWith("/actuator")
                || path.startsWith("/swagger-ui")
                || path.startsWith("/v3/api-docs")
                || path.startsWith("/swagger-resources")
                || path.startsWith("/webjars")
                || path.equals("/error")
                || path.equals("/favicon.ico");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        RateLimitResult result = limiter.tryAcquire(clientKey(request));
        response.setHeader("X-RateLimit-Limit", Long.toString(result.limit()));
        response.setHeader("X-RateLimit-Remaining", Long.toString(Math.max(0, result.remaining())));

        if (!result.allowed()) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", Long.toString(result.retryAfterSeconds()));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            ErrorResponse body = ErrorResponse.of(
                    HttpStatus.TOO_MANY_REQUESTS.value(),
                    HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase(),
                    "Rate limit exceeded",
                    request.getRequestURI());
            objectMapper.writeValue(response.getOutputStream(), body);
            return;
        }

        chain.doFilter(request, response);
    }

    private String clientKey(HttpServletRequest request) {
        // Only configured keys get their own bucket; otherwise a client could send a
        // fresh made-up key on every request and never be limited.
        String apiKey = request.getHeader("X-API-Key");
        if (apiKey != null && apiKeys.contains(apiKey.trim())) {
            return "key:" + apiKey.trim();
        }
        // Never read X-Forwarded-For here: its first entry is whatever the client
        // sent. With server.forward-headers-strategy=native the container sets
        // getRemoteAddr() from trusted proxies only.
        return "ip:" + request.getRemoteAddr();
    }
}
