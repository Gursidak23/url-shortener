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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * Access control with accounts, end to end over real HTTP: only redirects, the
 * health probe, the web app's files and sign-up/sign-in are public; every
 * account sees only its own links; the admin sees all and alone reaches metrics.
 *
 * <p>Runs on the default no-Docker {@code local} profile (embedded PostgreSQL).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.security.user.name=owner",
        "spring.security.user.password=test-pass",
        "app.accounts.remember-me-key=test-remember-key",
        // Every test signs up from 127.0.0.1.
        "app.accounts.signups-per-hour=1000"
})
class SecurityIT {

    private static final String OWNER = "Basic " + Base64.getEncoder()
            .encodeToString("owner:test-pass".getBytes(StandardCharsets.UTF_8));
    private static final String WRONG = "Basic " + Base64.getEncoder()
            .encodeToString("owner:nope".getBytes(StandardCharsets.UTF_8));
    private static final String PASSWORD = "correct horse battery";

    // java.net.http does not follow redirects by default, so 302s stay visible.
    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @LocalServerPort
    int port;

    // ---------------------------------------------------------------- public surface

    @Test
    void creatingALinkRequiresSignIn() throws Exception {
        HttpResponse<String> response = new Browser().send("POST", "/api/v1/urls", createBody());
        assertThat(response.statusCode()).isEqualTo(401);
        // No Basic challenge, so browsers don't show their own password pop-up.
        assertThat(response.headers().firstValue("WWW-Authenticate")).isEmpty();
    }

    @Test
    void cookielessWritesWithoutCredentialsAreRefused() throws Exception {
        // No cookies, no CSRF token, no Basic header: refused before reaching the API
        // (403 from the CSRF check, which runs ahead of the sign-in check).
        assertThat(send("POST", "/api/v1/urls", createBody(), null).statusCode()).isIn(401, 403);
    }

    @Test
    void wrongBasicPasswordIsRejected() throws Exception {
        assertThat(send("POST", "/api/v1/urls", createBody(), WRONG).statusCode()).isEqualTo(401);
    }

    @Test
    void listingLinksRequiresSignIn() throws Exception {
        assertThat(send("GET", "/api/v1/urls", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void editingALinkRequiresSignIn() throws Exception {
        String code = createAsOwner();
        String body = "{\"url\":\"https://attacker.example.com/phish\"}";

        assertThat(new Browser().send("PATCH", "/api/v1/urls/" + code, body).statusCode()).isEqualTo(401);
        assertThat(send("GET", "/" + code, null, null).headers().firstValue("Location"))
                .hasValue("https://example.com/original");
    }

    @Test
    void deletingALinkRequiresSignIn() throws Exception {
        String code = createAsOwner();

        assertThat(new Browser().send("DELETE", "/api/v1/urls/" + code, null).statusCode()).isEqualTo(401);
        assertThat(send("GET", "/" + code, null, null).statusCode()).isEqualTo(302);
    }

    @Test
    void appShellIsPublicSoItCanShowTheSignInScreen() throws Exception {
        assertThat(send("GET", "/", null, null).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/js/app.js", null, null).statusCode()).isEqualTo(200);
    }

    @Test
    void sessionEndpointSaysSignedOutAndOffersSignup() throws Exception {
        JsonNode session = json.readTree(send("GET", "/api/v1/auth/session", null, null).body());
        assertThat(session.get("signedIn").asBoolean()).isFalse();
        assertThat(session.get("signupEnabled").asBoolean()).isTrue();
        assertThat(session.get("inviteRequired").asBoolean()).isFalse();
    }

    @Test
    void metricsRequireSignIn() throws Exception {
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
    void ownerCanStillUseBasicAuthFromScripts() throws Exception {
        assertThat(send("POST", "/api/v1/urls", createBody(), OWNER).statusCode()).isEqualTo(201);
        assertThat(send("GET", "/actuator/prometheus", null, OWNER).statusCode()).isEqualTo(200);
    }

    // ---------------------------------------------------------------- accounts

    @Test
    void signUpSignsYouInAndYouCanCreateLinks() throws Exception {
        Browser alice = new Browser();
        HttpResponse<String> signup = alice.signup(newName("alice"), PASSWORD);

        assertThat(signup.statusCode()).isEqualTo(201);
        assertThat(json.readTree(signup.body()).get("signedIn").asBoolean()).isTrue();
        assertThat(alice.cookies).containsKey("JSESSIONID");

        HttpResponse<String> created = alice.send("POST", "/api/v1/urls", createBody());
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(json.readTree(alice.send("GET", "/api/v1/auth/session", null).body())
                .get("admin").asBoolean()).isFalse();
    }

    @Test
    void signInWithWrongPasswordFailsWithoutSayingWhichPartWasWrong() throws Exception {
        String name = newName("bob");
        new Browser().signup(name, PASSWORD);

        Browser stranger = new Browser();
        HttpResponse<String> wrong = stranger.login(name, "not the password", false);
        HttpResponse<String> unknown = stranger.login(newName("nobody"), PASSWORD, false);

        assertThat(wrong.statusCode()).isEqualTo(401);
        assertThat(unknown.statusCode()).isEqualTo(401);
        assertThat(json.readTree(wrong.body()).get("message").asText())
                .isEqualTo(json.readTree(unknown.body()).get("message").asText());
    }

    @Test
    void usersOnlySeeTheirOwnLinks() throws Exception {
        Browser alice = new Browser();
        alice.signup(newName("alice"), PASSWORD);
        Browser bob = new Browser();
        bob.signup(newName("bob"), PASSWORD);

        String code = json.readTree(alice.send("POST", "/api/v1/urls", createBody()).body())
                .get("shortCode").asText();

        assertThat(bob.send("GET", "/api/v1/urls/" + code, null).statusCode()).isEqualTo(404);
        assertThat(bob.send("GET", "/api/v1/stats/" + code + "/activity", null).statusCode()).isEqualTo(404);
        assertThat(bob.send("GET", "/api/v1/urls/" + code + "/qr", null).statusCode()).isEqualTo(404);
        assertThat(bob.send("PATCH", "/api/v1/urls/" + code, "{\"url\":\"https://evil.example\"}").statusCode())
                .isEqualTo(404);
        assertThat(bob.send("DELETE", "/api/v1/urls/" + code, null).statusCode()).isEqualTo(404);
        assertThat(bob.send("GET", "/api/v1/urls", null).body()).doesNotContain(code);

        assertThat(alice.send("GET", "/api/v1/urls", null).body()).contains(code);
        assertThat(send("GET", "/" + code, null, null).headers().firstValue("Location"))
                .hasValue("https://example.com/original");
    }

    @Test
    void adminSeesEveryonesLinksWithTheirOwner() throws Exception {
        Browser carol = new Browser();
        String name = newName("carol");
        carol.signup(name, PASSWORD);
        String code = json.readTree(carol.send("POST", "/api/v1/urls", createBody()).body())
                .get("shortCode").asText();

        Browser admin = new Browser();
        assertThat(admin.login("owner", "test-pass", false).statusCode()).isEqualTo(200);

        JsonNode meta = json.readTree(admin.send("GET", "/api/v1/urls/" + code, null).body());
        assertThat(meta.get("owner").asText()).isEqualTo(name);
        assertThat(admin.send("GET", "/api/v1/urls", null).body()).contains(code);
    }

    @Test
    void metricsAndAdminEndpointsAreAdminOnly() throws Exception {
        Browser dave = new Browser();
        dave.signup(newName("dave"), PASSWORD);

        assertThat(dave.send("GET", "/actuator/prometheus", null).statusCode()).isEqualTo(403);
        assertThat(dave.send("GET", "/api/v1/admin/shards", null).statusCode()).isEqualTo(403);
    }

    @Test
    void cookieRequestsWithoutTheCsrfTokenAreRefused() throws Exception {
        Browser erin = new Browser();
        erin.signup(newName("erin"), PASSWORD);
        erin.sendCsrfHeader = false;

        assertThat(erin.send("POST", "/api/v1/urls", createBody()).statusCode()).isEqualTo(403);
    }

    @Test
    void rememberMeCookieSignsYouBackInAfterTheSessionIsGone() throws Exception {
        Browser frank = new Browser();
        String name = newName("frank");
        frank.signup(name, PASSWORD);
        Browser fresh = new Browser();
        assertThat(fresh.login(name, PASSWORD, true).statusCode()).isEqualTo(200);
        assertThat(fresh.cookies).containsKey("ce_remember");

        // Simulates a restart (sessions are in memory): only the remember-me cookie survives.
        fresh.cookies.remove("JSESSIONID");
        JsonNode session = json.readTree(fresh.send("GET", "/api/v1/auth/session", null).body());
        assertThat(session.get("signedIn").asBoolean()).isTrue();
        assertThat(session.get("username").asText()).isEqualTo(name);
    }

    @Test
    void signOutEndsTheSession() throws Exception {
        Browser gina = new Browser();
        gina.signup(newName("gina"), PASSWORD);

        assertThat(gina.send("POST", "/api/v1/auth/logout", null).statusCode()).isEqualTo(204);
        assertThat(gina.send("GET", "/api/v1/urls", null).statusCode()).isEqualTo(401);
    }

    @Test
    void duplicateUsernameAndWeakPasswordAreRefused() throws Exception {
        String name = newName("hank");
        assertThat(new Browser().signup(name, PASSWORD).statusCode()).isEqualTo(201);
        assertThat(new Browser().signup(name.toUpperCase(), PASSWORD).statusCode()).isEqualTo(409);
        assertThat(new Browser().signup(newName("ivy"), "short").statusCode()).isEqualTo(400);
        assertThat(new Browser().signup("a", PASSWORD).statusCode()).isEqualTo(400);
    }

    // ---------------------------------------------------------------- helpers

    /** A browser: keeps cookies and echoes the XSRF-TOKEN cookie in X-XSRF-TOKEN, like the web app. */
    private final class Browser {

        final Map<String, String> cookies = new LinkedHashMap<>();
        boolean sendCsrfHeader = true;

        Browser() throws Exception {
            send("GET", "/api/v1/auth/session", null);
        }

        HttpResponse<String> signup(String username, String password) throws Exception {
            return send("POST", "/api/v1/auth/signup",
                    "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}");
        }

        HttpResponse<String> login(String username, String password, boolean remember) throws Exception {
            return send("POST", "/api/v1/auth/login", "{\"username\":\"" + username + "\",\"password\":\""
                    + password + "\",\"remember\":" + remember + "}");
        }

        HttpResponse<String> send(String method, String path, String body) throws IOException, InterruptedException {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body))
                    .header("Content-Type", "application/json");
            if (!cookies.isEmpty()) {
                request.header("Cookie", cookies.entrySet().stream()
                        .map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining("; ")));
            }
            if (sendCsrfHeader && cookies.containsKey("XSRF-TOKEN") && !"GET".equals(method)) {
                request.header("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN"));
            }
            HttpResponse<String> response = http.send(request.build(), BodyHandlers.ofString());
            for (String header : response.headers().allValues("Set-Cookie")) {
                String pair = header.split(";", 2)[0];
                String name = pair.substring(0, pair.indexOf('='));
                String value = pair.substring(pair.indexOf('=') + 1);
                boolean cleared = value.isEmpty() || header.toLowerCase().contains("max-age=0");
                if (cleared) {
                    cookies.remove(name);
                } else {
                    cookies.put(name, value);
                }
            }
            return response;
        }
    }

    private static String newName(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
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
