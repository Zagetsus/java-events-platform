package io.github.zagetsus.events.event.infrastructure.adapter.in.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import io.github.zagetsus.events.PostgresTestConfiguration;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@Transactional(isolation = Isolation.READ_COMMITTED)
class EventControllerTest {

    private static final UUID ORGANIZER_ID = UUID.randomUUID();
    private static final String BASE_URL = "/api/v1/events";
    private static final String TITLE = "Software Architecture Conference";

    private final RequestPostProcessor actor = jwt().jwt(token -> token.subject(ORGANIZER_ID.toString()))
            .authorities(new SimpleGrantedAuthority("ROLE_ORGANIZER"));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private Clock clock;

    @Test
    void shouldCreateEvent() throws Exception {
        var body = requestBody(clock.instant().plus(30, ChronoUnit.DAYS), 100);

        var response = mockMvc.perform(post(BASE_URL)
                        .with(actor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andReturn()
                .getResponse();

        String eventId = JsonPath.read(response.getContentAsString(), "$.id");

        assertEquals(BASE_URL + "/" + eventId, response.getHeader(HttpHeaders.LOCATION));

        var persistedTitle = jdbcClient
                .sql("""
                SELECT title
                FROM events
                WHERE id = :id
                """)
                .param("id", UUID.fromString(eventId))
                .query(String.class)
                .single();

        assertEquals(TITLE, persistedTitle);
    }

    @Test
    void shouldAccept255UnicodeCodePointsAfterTrimming() throws Exception {
        var title = "🐺".repeat(255);
        var body = requestBody(clock.instant().plus(1, ChronoUnit.DAYS), 1, "  " + title + "  ");

        var response = mockMvc.perform(post(BASE_URL)
                        .with(actor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse();

        mockMvc.perform(get(response.getHeader(HttpHeaders.LOCATION)).with(actor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value(title));
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "a", "🐺"})
    void shouldRejectBlankOrOversizedTitles(String character) throws Exception {
        var body = requestBody(clock.instant().plus(1, ChronoUnit.DAYS), 1, character.repeat(256));
        mockMvc.perform(post(BASE_URL)
                        .with(actor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void shouldRejectInvalidCapacity() throws Exception {
        var body = requestBody(clock.instant().plus(30, ChronoUnit.DAYS), 0);

        mockMvc.perform(post(BASE_URL)
                        .with(actor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void shouldRejectEventStartingInThePast() throws Exception {
        var body = requestBody(clock.instant().minus(1, ChronoUnit.DAYS), 100);

        mockMvc.perform(post(BASE_URL)
                        .with(actor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Event must start in the future"));
    }

    @Test
    void shouldGetEventById() throws Exception {
        var startsAt = clock.instant().plus(30, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

        var body = requestBody(startsAt, 100);

        String organizerId = JsonPath.read(body, "$.organizerId");

        var creationResponse = mockMvc.perform(post(BASE_URL)
                        .with(actor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse();

        String eventId = JsonPath.read(creationResponse.getContentAsString(), "$.id");

        mockMvc.perform(get(BASE_URL + "/{eventId}", eventId).with(actor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(eventId))
                .andExpect(jsonPath("$.organizerId").value(organizerId))
                .andExpect(jsonPath("$.title").value(TITLE))
                .andExpect(jsonPath("$.startsAt").value(startsAt.toString()))
                .andExpect(jsonPath("$.capacity").value(100))
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void shouldReturnNotFoundWhenEventDoesNotExist() throws Exception {
        var eventId = UUID.randomUUID();

        mockMvc.perform(get(BASE_URL + "/{eventId}", eventId).with(actor))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Event not found"))
                .andExpect(jsonPath("$.detail").value("Event not found: " + eventId));
    }

    @Test
    void shouldRejectInvalidEventId() throws Exception {
        mockMvc.perform(get(BASE_URL + "/invalid-uuid").with(actor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void shouldCancelEventAndKeepItAvailableForRetrieval() throws Exception {

        var body = requestBody(clock.instant().plus(30, ChronoUnit.DAYS), 100);

        var creationResponse = mockMvc.perform(post(BASE_URL)
                        .with(actor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse();

        String eventId = JsonPath.read(creationResponse.getContentAsString(), "$.id");

        mockMvc.perform(post(BASE_URL + "/{eventId}/cancel", eventId).with(actor))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        mockMvc.perform(get(BASE_URL + "/{eventId}", eventId).with(actor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        var persistedStatus = jdbcClient
                .sql("""
                    SELECT status
                    FROM events
                    WHERE id = :id
                    """)
                .param("id", UUID.fromString(eventId))
                .query(String.class)
                .single();

        assertEquals("CANCELLED", persistedStatus);
    }

    @Test
    void shouldReturnNotFoundWhenCancellingUnknownEvent() throws Exception {

        mockMvc.perform(post(BASE_URL + "/{eventId}/cancel", UUID.randomUUID()).with(actor))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.reason").value("EVENT_NOT_FOUND"));
    }

    @Test
    void shouldRejectCancellationOfAlreadyCancelledEvent() throws Exception {

        var body = requestBody(clock.instant().plus(30, ChronoUnit.DAYS), 100);

        var creationResponse = mockMvc.perform(post(BASE_URL)
                        .with(actor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse();

        String eventId = JsonPath.read(creationResponse.getContentAsString(), "$.id");

        mockMvc.perform(post(BASE_URL + "/{eventId}/cancel", eventId).with(actor))
                .andExpect(status().isNoContent());

        mockMvc.perform(post(BASE_URL + "/{eventId}/cancel", eventId).with(actor))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.reason").value("CANCELLATION_NOT_ALLOWED"));
    }

    @Test
    void shouldRejectInvalidEventCancellationIdentifier() throws Exception {

        mockMvc.perform(post(BASE_URL + "/{eventId}/cancel", "invalid-id").with(actor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    private String requestBody(Instant startsAt, int capacity) {
        return requestBody(startsAt, capacity, TITLE);
    }

    private String requestBody(Instant startsAt, int capacity, String title) {
        return """
                {
                    "organizerId": "%s",
                    "title": "%s",
                    "startsAt": "%s",
                    "capacity": %d
                }
                """.formatted(ORGANIZER_ID, title, startsAt, capacity);
    }
}
