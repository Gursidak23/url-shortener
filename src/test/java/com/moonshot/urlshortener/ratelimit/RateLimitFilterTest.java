package com.moonshot.urlshortener.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonshot.urlshortener.config.AppProperties;
import com.moonshot.urlshortener.support.TestProps;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Which bucket a request is charged to. A client must not be able to pick its own
 * bucket: an unknown X-API-Key or a forged X-Forwarded-For header would otherwise
 * give it a fresh allowance on every request.
 */
class RateLimitFilterTest {

    /** Records the bucket key it was asked for and always allows. */
    private static final class RecordingLimiter implements RateLimiter {
        final List<String> keys = new ArrayList<>();

        @Override
        public RateLimitResult tryAcquire(String clientKey) {
            keys.add(clientKey);
            return new RateLimitResult(true, 100, 99, 0);
        }
    }

    private final RecordingLimiter limiter = new RecordingLimiter();

    private String bucketFor(MockHttpServletRequest request, List<String> configuredKeys) throws Exception {
        AppProperties props = TestProps.withRatelimit(new AppProperties.Ratelimit(true, 100, 50, 120, configuredKeys));
        new RateLimitFilter(limiter, new ObjectMapper(), props)
                .doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        return limiter.keys.get(limiter.keys.size() - 1);
    }

    private static MockHttpServletRequest requestFrom(String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/urls/abc");
        request.setRemoteAddr(remoteAddr);
        return request;
    }

    @Test
    void unknownApiKeyIsChargedToTheClientIp() throws Exception {
        MockHttpServletRequest request = requestFrom("203.0.113.7");
        request.addHeader("X-API-Key", "made-up-key-" + System.nanoTime());

        assertThat(bucketFor(request, List.of("real-key"))).isEqualTo("ip:203.0.113.7");
    }

    @Test
    void configuredApiKeyGetsItsOwnBucket() throws Exception {
        MockHttpServletRequest request = requestFrom("203.0.113.7");
        request.addHeader("X-API-Key", "real-key");

        assertThat(bucketFor(request, List.of("real-key"))).isEqualTo("key:real-key");
    }

    @Test
    void forgedForwardedForHeaderIsIgnored() throws Exception {
        // The real client address is resolved by the servlet container from trusted
        // proxies only (server.forward-headers-strategy=native), never from the raw header.
        MockHttpServletRequest request = requestFrom("203.0.113.7");
        request.addHeader("X-Forwarded-For", "198.51.100.99");

        assertThat(bucketFor(request, List.of())).isEqualTo("ip:203.0.113.7");
    }
}
