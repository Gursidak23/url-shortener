package com.moonshot.urlshortener;

import com.moonshot.urlshortener.support.TestOwner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.time.Duration;
import java.util.Map;

import com.moonshot.urlshortener.dto.ShortenResponse;
import com.moonshot.urlshortener.dto.StatsResponse;
import com.moonshot.urlshortener.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

class AnalyticsIT extends AbstractIntegrationTest {

    @LocalServerPort
    int port;

    private final TestRestTemplate rest = new TestRestTemplate(new RestTemplateBuilder()
            .requestFactory(() -> new SimpleClientHttpRequestFactory() {
                @Override
                protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
                    super.prepareConnection(connection, httpMethod);
                    connection.setInstanceFollowRedirects(false);
                }
            }), TestOwner.USERNAME, TestOwner.PASSWORD);

    @Test
    void clicksArePublishedAndAggregated() {
        ShortenResponse created = rest.postForEntity(api("/api/v1/urls"),
                json(Map.of("url", "https://example.com/analytics")), ShortenResponse.class).getBody();
        assertThat(created).isNotNull();
        String code = created.shortCode();

        int clicks = 3;
        for (int i = 0; i < clicks; i++) {
            rest.getForEntity(api("/" + code), Void.class);
        }

        // The pipeline is asynchronous (Kafka -> consumer -> DB upsert), so poll.
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(500)).untilAsserted(() -> {
            StatsResponse stats = rest.getForObject(api("/api/v1/stats/" + code), StatsResponse.class);
            assertThat(stats).isNotNull();
            assertThat(stats.clickCount()).isGreaterThanOrEqualTo(clicks);
            assertThat(stats.lastAccessed()).isNotNull();
        });
    }

    private String api(String path) {
        return "http://localhost:" + port + path;
    }

    private HttpEntity<Map<String, Object>> json(Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(body, headers);
    }
}
