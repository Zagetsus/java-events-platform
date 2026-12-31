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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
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
                "missing-token-use",
                "id-token",
                "wrong-token-use",
                "array-token-use",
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
            case "missing-token-use" -> claims.claim("token_use", null);
            case "id-token" -> claims.claim("token_use", "id").claim("typ", "ID");
            case "wrong-token-use" -> claims.claim("token_use", "ACCESS");
            case "array-token-use" -> claims.claim("token_use", List.of("access"));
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
        return send(method, path, token, null);
    }

    private HttpResponse<String> send(String method, String path, String token, String body) throws Exception {
        var publisher = body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body);
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .method(method, publisher);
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

    @Nested
    class Ownership {
        private final UUID other = UUID.randomUUID();
        private final UUID participant = UUID.randomUUID();
        private final UUID waiting = UUID.randomUUID();

        @Autowired
        private JdbcClient jdbc;

        @AfterEach
        void cleanUp() {
            var scope = " WHERE event_id IN (SELECT id FROM events WHERE organizer_id IN (?, ?))";
            for (var table : List.of("outbox_messages", "waitlist_entries", "registrations")) {
                jdbc.sql("DELETE FROM " + table + scope).params(actor, other).update();
            }
            jdbc.sql("DELETE FROM events WHERE organizer_id IN (?, ?)")
                    .params(actor, other)
                    .update();
        }

        @Test
        void shouldRejectImpersonationBeforeCreationOrEnrollment() throws Exception {
            forbidden(EVENTS, tokens.bearer(actor, "ORGANIZER"), eventBody(other));
            var path = createEvent();
            var token = tokens.bearer(other, "PARTICIPANT");
            forbidden(path + "/registrations", token, participantBody(participant));
            enroll(path + "/registrations", participant);
            forbidden(path + "/waitlist", token, participantBody(waiting));
        }

        @Test
        void shouldCheckOrganizerBeforeInvalidationAndBeforeTerminalState() throws Exception {
            var path = createEvent();
            var registration = enroll(path + "/registrations", participant);
            var entry = enroll(path + "/waitlist", waiting);
            var cancel = path + "/cancel";
            forbidden(cancel, tokens.bearer(other, "ORGANIZER"), null);
            forbidden(cancel, allRoles(other), null);

            var owner = tokens.bearer(actor, "ORGANIZER");
            assertEquals(204, send("POST", cancel, owner).statusCode());
            var event = mapper.readTree(send("GET", path, owner).body());
            assertEquals("CANCELLED", event.get("status").asString());
            assertEquals(actor.toString(), event.get("organizerId").asString());
            hiddenRegistration(path, registration, allRoles(other));
            hiddenEntry(path, entry, allRoles(other));
            forbidden(cancel, allRoles(other), null);
            assertEquals(409, send("POST", cancel, owner).statusCode());
        }

        @Test
        void shouldHideMissingForeignAndCrossEventParticipation() throws Exception {
            var path = createEvent();
            var second = createEvent();
            var registration = enroll(path + "/registrations", participant);
            var entry = enroll(path + "/waitlist", waiting);

            var owner = tokens.bearer(participant, "PARTICIPANT");
            var queued = tokens.bearer(waiting, "PARTICIPANT");
            hiddenRegistration(path, registration, queued);
            hiddenEntry(path, entry, owner);
            hiddenRegistration(path, registration, allRoles(other));
            hiddenEntry(path, entry, allRoles(other));
            hiddenRegistration(path, registration, allRoles(actor));
            hiddenEntry(path, entry, allRoles(actor));
            hiddenRegistration(second, registration, owner);
            hiddenEntry(second, entry, queued);
            hiddenRegistration(path, UUID.randomUUID(), owner);
            hiddenEntry(path, UUID.randomUUID(), queued);

            assertEquals(
                    204, send("DELETE", path + "/waitlist/" + entry, queued).statusCode());
            hiddenEntry(path, entry, allRoles(other));
            assertEquals(
                    409, send("DELETE", path + "/waitlist/" + entry, queued).statusCode());
        }

        @Test
        void shouldPromoteOnlyAfterOwnerCancellationAndHideTerminalRecords() throws Exception {
            var path = createEvent();
            var registration = enroll(path + "/registrations", participant);
            var entry = enroll(path + "/waitlist", waiting);
            enroll(path + "/waitlist", other);

            hiddenRegistration(path, registration, allRoles(other));
            var cancel = path + "/registrations/" + registration;
            var owner = tokens.bearer(participant, "PARTICIPANT");
            assertEquals(204, send("DELETE", cancel, owner).statusCode());

            assertEquals(waiting, jdbc.sql("""
                    SELECT participant_id FROM registrations
                    WHERE event_id = (SELECT id FROM events WHERE organizer_id = ?) AND status = 'CONFIRMED'
                    """).param(actor).query(UUID.class).single());
            assertEquals(
                    "PROMOTED",
                    jdbc.sql("SELECT status FROM waitlist_entries WHERE id = ?")
                            .param(entry)
                            .query(String.class)
                            .single());
            assertEquals(
                    List.of(
                            "event.created",
                            "registration.confirmed",
                            "waitlist.joined",
                            "waitlist.joined",
                            "registration.cancelled",
                            "waitlist.promoted"),
                    jdbc.sql("""
                    SELECT event_type FROM outbox_messages
                    WHERE event_id = (SELECT id FROM events WHERE organizer_id = ?) ORDER BY outbox_sequence
                    """).param(actor).query(String.class).list());

            hiddenRegistration(path, registration, allRoles(other));
            hiddenEntry(path, entry, allRoles(other));
            assertEquals(409, send("DELETE", cancel, owner).statusCode());
        }

        private String allRoles(UUID subject) throws Exception {
            return tokens.sign(tokens.claims(subject).claim("roles", List.of("PARTICIPANT", "ORGANIZER", "OPERATOR")));
        }

        private String eventBody(UUID organizer) {
            return """
                    {"organizerId":"%s","title":"Ownership","capacity":1,"startsAt":"%s"}
                    """.formatted(organizer, Instant.now().plusSeconds(3600));
        }

        private String participantBody(UUID id) {
            return "{\"participantId\":\"" + id + "\"}";
        }

        private String createEvent() throws Exception {
            return EVENTS + "/" + createdId(send("POST", EVENTS, tokens.bearer(actor, "ORGANIZER"), eventBody(actor)));
        }

        private UUID enroll(String path, UUID subject) throws Exception {
            return createdId(send("POST", path, tokens.bearer(subject, "PARTICIPANT"), participantBody(subject)));
        }

        private UUID createdId(HttpResponse<String> response) {
            assertEquals(201, response.statusCode(), response.body());
            return UUID.fromString(mapper.readTree(response.body()).get("id").asString());
        }

        private void forbidden(String path, String token, String body) throws Exception {
            var before = snapshot();
            assertProblem(send("POST", path, token, body), 403);
            assertEquals(before, snapshot());
        }

        private void hiddenRegistration(String path, UUID id, String token) throws Exception {
            hidden(path + "/registrations/" + id, token, "REGISTRATION_NOT_FOUND", "Registration not found: " + id);
        }

        private void hiddenEntry(String path, UUID id, String token) throws Exception {
            hidden(path + "/waitlist/" + id, token, "WAITLIST_ENTRY_NOT_FOUND", "Waitlist entry not found: " + id);
        }

        private void hidden(String path, String token, String reason, String detail) throws Exception {
            var before = snapshot();
            var response = send("DELETE", path, token);
            assertEquals(404, response.statusCode());
            var problem = mapper.readTree(response.body());
            assertEquals(reason, problem.get("reason").asString());
            assertEquals(detail, problem.get("detail").asString());
            assertEquals(before, snapshot());
        }

        private String snapshot() {
            return jdbc.sql("""
                    WITH scoped AS (SELECT * FROM events WHERE organizer_id IN (?, ?))
                    SELECT CAST(jsonb_build_object(
                        'events', (SELECT jsonb_agg(e ORDER BY id) FROM scoped e),
                        'registrations', (SELECT jsonb_agg(r ORDER BY id) FROM registrations r
                            WHERE event_id IN (SELECT id FROM scoped)),
                        'waitlist', (SELECT jsonb_agg(w ORDER BY id) FROM waitlist_entries w
                            WHERE event_id IN (SELECT id FROM scoped)),
                        'outbox', (SELECT jsonb_agg(o ORDER BY id) FROM outbox_messages o
                            WHERE event_id IN (SELECT id FROM scoped))
                    ) AS text)
                    """).params(actor, other).query(String.class).single();
        }
    }
}
