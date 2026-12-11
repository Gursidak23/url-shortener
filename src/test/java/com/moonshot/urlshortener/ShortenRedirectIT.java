package com.moonshot.urlshortener;

import com.moonshot.urlshortener.support.TestOwner;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Map;

import com.moonshot.urlshortener.dto.ShortenResponse;
import com.moonshot.urlshortener.dto.UrlMetadataResponse;
import com.moonshot.urlshortener.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

class ShortenRedirectIT extends AbstractIntegrationTest {

    @LocalServerPort
    int port;

    // A TestRestTemplate that does NOT follow redirects, so we can assert 302s.
    private final TestRestTemplate rest = new TestRestTemplate(new RestTemplateBuilder()
            .requestFactory(() -> new SimpleClientHttpRequestFactory() {
                @Override
                protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
                    super.prepareConnection(connection, httpMethod);
                    connection.setInstanceFollowRedirects(false);
                }
            }), TestOwner.USERNAME, TestOwner.PASSWORD);

    @Test
    void shortenThenRedirect() {
        ShortenResponse created = rest.postForEntity(api("/api/v1/urls"),
                json(Map.of("url", "https://example.com/page")), ShortenResponse.class).getBody();

        assertThat(created).isNotNull();
        assertThat(created.shortCode()).isNotBlank();
        assertThat(created.shortUrl()).endsWith("/" + created.shortCode());

        ResponseEntity<Void> redirect = rest.getForEntity(api("/" + created.shortCode()), Void.class);
        assertThat(redirect.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(redirect.getHeaders().getLocation()).isEqualTo(URI.create("https://example.com/page"));
    }

    @Test
    void unknownCodeReturns404() {
        ResponseEntity<String> response = rest.getForEntity(api("/missing999"), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void invalidUrlReturns400() {
        ResponseEntity<String> response = rest.postForEntity(api("/api/v1/urls"),
                json(Map.of("url", "not a url")), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void customAliasAndDuplicateConflict() {
        ResponseEntity<ShortenResponse> first = rest.postForEntity(api("/api/v1/urls"),
                json(Map.of("url", "https://example.com", "customAlias", "mybrand")), ShortenResponse.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(first.getBody()).isNotNull();
        assertThat(first.getBody().shortCode()).isEqualTo("mybrand");

        ResponseEntity<String> duplicate = rest.postForEntity(api("/api/v1/urls"),
                json(Map.of("url", "https://example.com/other", "customAlias", "mybrand")), String.class);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void metadataEndpointReturnsDetails() {
        ShortenResponse created = rest.postForEntity(api("/api/v1/urls"),
                json(Map.of("url", "https://example.com/meta")), ShortenResponse.class).getBody();
        assertThat(created).isNotNull();

        ResponseEntity<UrlMetadataResponse> meta = rest.getForEntity(
                api("/api/v1/urls/" + created.shortCode()), UrlMetadataResponse.class);
        assertThat(meta.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meta.getBody()).isNotNull();
        assertThat(meta.getBody().longUrl()).isEqualTo("https://example.com/meta");
        assertThat(meta.getBody().expired()).isFalse();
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
