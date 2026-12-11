package com.moonshot.urlshortener;

import com.moonshot.urlshortener.support.TestOwner;
import static org.assertj.core.api.Assertions.assertThat;

import com.moonshot.urlshortener.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

/**
 * Verifies the token-bucket limiter. Uses a tiny capacity with zero refill and a
 * dedicated API key so the bucket is isolated from other integration tests that
 * share the same Redis container.
 */
@TestPropertySource(properties = {
        "app.ratelimit.capacity=2",
        "app.ratelimit.api-keys=rl-test-key",
        "app.ratelimit.refill-per-second=0"
})
class RateLimitIT extends AbstractIntegrationTest {

    @LocalServerPort
    int port;

    private final TestRestTemplate rest = new TestRestTemplate(TestOwner.USERNAME, TestOwner.PASSWORD);

    @Test
    void returns429AfterCapacityExhausted() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-API-Key", "rl-test-key");
        HttpEntity<Void> request = new HttpEntity<>(headers);
        String url = "http://localhost:" + port + "/api/v1/urls/doesnotexist";

        ResponseEntity<String> first = rest.exchange(url, HttpMethod.GET, request, String.class);
        ResponseEntity<String> second = rest.exchange(url, HttpMethod.GET, request, String.class);
        ResponseEntity<String> third = rest.exchange(url, HttpMethod.GET, request, String.class);

        // First two consume the two tokens (the missing code yields 404, which is fine).
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        // Third is blocked by the limiter.
        assertThat(third.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(third.getHeaders().getFirst("X-RateLimit-Limit")).isEqualTo("2");
        assertThat(third.getHeaders().getFirst("Retry-After")).isNotBlank();
    }
}
