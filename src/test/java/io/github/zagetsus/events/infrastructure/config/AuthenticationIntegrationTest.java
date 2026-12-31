package io.github.zagetsus.events.infrastructure.config;

import static org.junit.jupiter.api.Assertions.*;

import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import io.github.zagetsus.events.JwtTestConfiguration.Tokens;
import io.github.zagetsus.events.PostgresTestConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "API_DOCS_ENABLED=false")
@Import(PostgresTestConfiguration.class)
class AuthenticationIntegrationTest {
    private static final String EVENTS = "/api/v1/events";
    private static final String EVENT = EVENTS + "/" + UUID.randomUUID();
    private final UUID actor = UUID.randomUUID();

    @LocalServerPort
    private int port;

    @Autowired
    private Tokens tokens;

    @Autowired
    private JsonMapper mapper;

    @Test
    void shouldChallengeMissingAndMalformedCredentials() throws Exception {
        assertProblem(send("GET", EVENT, null), 401);
        assertProblem(send("GET", EVENT, "Bearer malformed"), 401);
        assertProblem(send("POST", EVENTS, null), 401);
    }

    @Test
    void shouldRejectAnUntrustedSignatureEvenWithTheSameKeyId() throws Exception {
        var other = new Tokens(new RSAKeyGenerator(2048).keyID("test").generate());
        assertProblem(send("GET", EVENT, other.bearer(actor, "OPERATOR")), 401);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "expired",
                "missing-exp",
                "future-nbf",
                "future-iat",
                "wrong-issuer",
                "missing-issuer",
                "wrong-audience",
                "missing-audience",
                "missing-sub",
                "invalid-sub",
                "short-sub"
            })
    void shouldRejectInvalidClaims(String scenario) throws Exception {
        var claims = tokens.claims(actor);
        var now = Instant.now();
        switch (scenario) {
            case "expired" -> claims.expirationTime(Date.from(now.minusSeconds(5)));
            case "missing-exp" -> claims.expirationTime(null);
            case "future-nbf" -> claims.notBeforeTime(Date.from(now.plusSeconds(30)));
            case "future-iat" -> claims.issueTime(Date.from(now.plusSeconds(30)));
            case "wrong-issuer" -> claims.issuer("https://another.example.test");
            case "missing-issuer" -> claims.issuer(null);
            case "wrong-audience" -> claims.audience("another-service");
            case "missing-audience" -> claims.claim("aud", null);
            case "missing-sub" -> claims.subject(null);
            case "invalid-sub" -> claims.subject("invalid");
            case "short-sub" -> claims.subject("1-2-3-4-5");
            default -> fail(scenario);
        }
        assertProblem(send("GET", EVENT, tokens.sign(claims)), 401);
    }

    @Test
    void shouldAcceptCurrentClaimsAndMultipleAudiencesWithoutStartingASession() throws Exception {
        var past = Date.from(Instant.now().minusSeconds(60));
        var token = tokens.sign(tokens.claims(actor)
                .issueTime(past)
                .notBeforeTime(past)
                .audience(List.of("another-service", "java-events-platform"))
                .claim("roles", List.of("PARTICIPANT", "OPERATOR")));
        assertEquals(200, send("GET", "/actuator/info", token).statusCode());
        assertProblem(send("GET", "/actuator/info", null), 401);
    }

    @Test
    void shouldAuthenticateWithoutGrantingRolesFromOtherClaims() throws Exception {
        var token = tokens.sign(tokens.claims(actor)
                .claim("scope", "ORGANIZER")
                .claim("authorities", List.of("ROLE_ORGANIZER"))
                .claim("roles", List.of("ROLE_ORGANIZER", "organizer", "ADMIN")));
        assertEquals(404, send("GET", EVENT, token).statusCode());
        assertProblem(send("POST", EVENTS, token), 403);
        assertProblem(send("POST", EVENTS, tokens.sign(tokens.claims(actor).claim("roles", "ORGANIZER"))), 403);
        assertEquals(404, send("GET", EVENT, tokens.sign(tokens.claims(actor))).statusCode());
    }

    @ParameterizedTest
    @CsvSource({
        "POST, '', ORGANIZER, PARTICIPANT, 400",
        "POST, /cancel, ORGANIZER, OPERATOR, 404",
        "POST, /registrations, PARTICIPANT, ORGANIZER, 400",
        "DELETE, /registrations/id, PARTICIPANT, OPERATOR, 400",
        "POST, /waitlist, PARTICIPANT, ORGANIZER, 400",
        "DELETE, /waitlist/id, PARTICIPANT, ORGANIZER, 400"
    })
    void shouldRestrictEachMutation(String method, String suffix, String allowed, String denied, int businessStatus)
            throws Exception {
        var path = suffix.isEmpty() ? EVENTS : EVENT + suffix;
        assertProblem(send(method, path, tokens.bearer(actor, denied)), 403);
        // Empty bodies, invalid IDs or missing events reach MVC only after authorization.
        assertEquals(
                businessStatus,
                send(method, path, tokens.bearer(actor, allowed)).statusCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/info", "/actuator/metrics", "/actuator/metrics/jvm.memory.used"})
    void shouldRestrictOperationsToOperators(String path) throws Exception {
        assertProblem(send("GET", path, null), 401);
        assertProblem(send("GET", path, tokens.bearer(actor, "ORGANIZER")), 403);
        assertEquals(200, send("GET", path, tokens.bearer(actor, "OPERATOR")).statusCode());
    }

    @Test
    void shouldExposeOnlyBasicHealthAnonymously() throws Exception {
        var response = send("GET", "/actuator/health", null);
        assertEquals(200, response.statusCode());
        assertEquals(mapper.readTree("{\"status\":\"UP\"}"), mapper.readTree(response.body()));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/docs",
                "/docs/scalar.js",
                "/v3/api-docs",
                "/v3/api-docs.yaml",
                "/actuator/env",
                "/error",
                "/unknown"
            })
    void shouldDenyUnlistedRoutesAndDisabledDocumentation(String path) throws Exception {
        assertProblem(send("GET", path, null), 401);
        assertProblem(send("GET", path, tokens.bearer(actor, "OPERATOR")), 403);
    }

    private HttpResponse<String> send(String method, String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (token != null) {
            request.header("Authorization", token);
        }
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            assertTrue(response.headers().allValues("Set-Cookie").isEmpty());
            return response;
        }
    }

    private void assertProblem(HttpResponse<String> response, int status) {
        assertEquals(status, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/problem+json"));
        var problem = mapper.readTree(response.body());
        assertEquals(status, problem.get("status").asInt());
        assertEquals(
                status == 401 ? "A valid bearer token is required." : "Access denied.",
                problem.get("detail").asString());
        if (status == 401) {
            assertEquals(
                    "Bearer", response.headers().firstValue("WWW-Authenticate").orElseThrow());
        }
    }
}
