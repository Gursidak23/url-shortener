package com.moonshot.urlshortener;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * Access control for a public deployment: only redirects and the health probe are
 * open; creating, listing, editing and deleting links, the dashboard and the
 * metrics endpoints all require the owner's credentials.
 *
 * <p>Runs on the default no-Docker {@code local} profile (embedded PostgreSQL).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.security.user.name=owner",
        "spring.security.user.password=test-pass"
})
class SecurityIT {

    private static final String OWNER = "Basic " + Base64.getEncoder()
            .encodeToString("owner:test-pass".getBytes(StandardCharsets.UTF_8));
    private static final String WRONG = "Basic " + Base64.getEncoder()
            .encodeToString("owner:nope".getBytes(StandardCharsets.UTF_8));

    // java.net.http does not follow redirects by default, so 302s stay visible.
    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @LocalServerPort
    int port;

    @Test
    void creatingALinkRequiresLogin() throws Exception {
        assertThat(send("POST", "/api/v1/urls", createBody(), null).statusCode()).isEqualTo(401);
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        assertThat(send("POST", "/api/v1/urls", createBody(), WRONG).statusCode()).isEqualTo(401);
    }

    @Test
    void listingLinksRequiresLogin() throws Exception {
        assertThat(send("GET", "/api/v1/urls", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void editingALinkRequiresLogin() throws Exception {
        String code = createAsOwner();
        String body = "{\"url\":\"https://attacker.example.com/phish\"}";

        assertThat(send("PATCH", "/api/v1/urls/" + code, body, null).statusCode()).isEqualTo(401);
        assertThat(send("GET", "/" + code, null, null).headers().firstValue("Location"))
                .hasValue("https://example.com/original");
    }

    @Test
    void deletingALinkRequiresLogin() throws Exception {
        String code = createAsOwner();

        assertThat(send("DELETE", "/api/v1/urls/" + code, null, null).statusCode()).isEqualTo(401);
        assertThat(send("GET", "/" + code, null, null).statusCode()).isEqualTo(302);
    }

    @Test
    void dashboardRequiresLogin() throws Exception {
        assertThat(send("GET", "/", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void metricsRequireLogin() throws Exception {
        assertThat(send("GET", "/actuator/prometheus", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void healthIsPublicButHidesComponentDetails() throws Exception {
        HttpResponse<String> response = send("GET", "/actuator/health", null, null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(json.readTree(response.body()).has("components")).isFalse();
    }

    @Test
    void redirectsArePublic() throws Exception {
        String code = createAsOwner();

        HttpResponse<String> redirect = send("GET", "/" + code, null, null);

        assertThat(redirect.statusCode()).isEqualTo(302);
        assertThat(redirect.headers().firstValue("Location")).hasValue("https://example.com/original");
    }

    @Test
    void unknownShortCodeIsStill404ForVisitors() throws Exception {
        assertThat(send("GET", "/missing999", null, null).statusCode()).isEqualTo(404);
    }

    @Test
    void ownerCanCreateLinks() throws Exception {
        assertThat(send("POST", "/api/v1/urls", createBody(), OWNER).statusCode()).isEqualTo(201);
    }

    private String createAsOwner() throws Exception {
        HttpResponse<String> created = send("POST", "/api/v1/urls", createBody(), OWNER);
        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode node = json.readTree(created.body());
        return node.get("shortCode").asText();
    }

    private static String createBody() {
        return "{\"url\":\"https://example.com/original\"}";
    }

    private HttpResponse<String> send(String method, String path, String body, String authorization)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body))
                .header("Content-Type", "application/json");
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return http.send(request.build(), BodyHandlers.ofString());
    }
}
