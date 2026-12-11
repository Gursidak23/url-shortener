package com.moonshot.urlshortener;

import com.moonshot.urlshortener.support.TestOwner;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * End-to-end checks that failures map to the right HTTP status.
 *
 * <p>Regression guard for a catch-all {@code @ExceptionHandler(Exception.class)}
 * that used to swallow Spring MVC's own exceptions, reporting an unknown URL, a
 * wrong HTTP method and an unparseable query parameter all as {@code 500}.
 *
 * <p>Runs on the default no-Docker {@code local} profile (embedded PostgreSQL),
 * so it needs no Testcontainers.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.security.user.name=" + TestOwner.USERNAME,
        "spring.security.user.password=" + TestOwner.PASSWORD
})
class ErrorHandlingIT {

    @LocalServerPort
    int port;

    private TestRestTemplate rest;

    @Autowired
    void setRest(TestRestTemplate rest) {
        // These checks are about status mapping for a signed-in owner.
        this.rest = rest.withBasicAuth(TestOwner.USERNAME, TestOwner.PASSWORD);
    }

    @Test
    void unknownPathReturns404NotServerError() {
        ResponseEntity<String> response = rest.getForEntity(url("/does-not-exist-here"), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).contains("\"status\":404");
    }

    @Test
    void unknownApiPathReturns404NotServerError() {
        ResponseEntity<String> response = rest.getForEntity(url("/api/v1/nope"), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void unsupportedMethodReturns405NotServerError() {
        ResponseEntity<String> response = rest.exchange(
                url("/api/v1/urls"), HttpMethod.DELETE, HttpEntity.EMPTY, String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
    }

    @Test
    void unparseableQueryParameterReturns400NotServerError() {
        ResponseEntity<String> response = rest.getForEntity(url("/api/v1/urls?limit=abc"), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).contains("limit");
    }

    @Test
    void unknownShortCodeStillReturns404() {
        ResponseEntity<String> response = rest.getForEntity(url("/missing999"), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void invalidUrlStillReturns400() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> response = rest.postForEntity(url("/api/v1/urls"),
                new HttpEntity<>("{\"url\":\"not a url\"}", headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }
}
