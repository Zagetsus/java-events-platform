package io.github.zagetsus.events.infrastructure.config;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.zagetsus.events.PostgresTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class OpenApiConfigurationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldDescribeLocalAuthorizationCodeFlowWithPkce() {
        var issuer = "https://localhost:8443/realms/java-events";
        var api = new OpenApiConfiguration().javaEventsPlatformOpenAPI(issuer);
        var flow = api.getComponents()
                .getSecuritySchemes()
                .get("localKeycloak")
                .getFlows()
                .getAuthorizationCode();
        assertEquals(issuer + "/protocol/openid-connect/auth", flow.getAuthorizationUrl());
        assertEquals(issuer + "/protocol/openid-connect/token", flow.getTokenUrl());
        assertEquals("SHA-256", flow.getExtensions().get("x-usePkce"));
        assertEquals("events-scalar", flow.getExtensions().get("x-scalar-client-id"));
        assertEquals("http://localhost:8080/docs", flow.getExtensions().get("x-scalar-redirect-uri"));
    }

    @Test
    void shouldExposeOpenApiDocumentation() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.openapi").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme")
                        .value("bearer"))
                .andExpect(
                        jsonPath("$.components.securitySchemes.localKeycloak").doesNotExist())
                .andExpect(jsonPath("$.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.info.title").value("Java Events Platform"))
                .andExpect(jsonPath("$.info.version").value("v1"));
    }

    @Test
    void shouldDocumentCreateEventContract() throws Exception {
        var operation = "$.paths['/api/v1/events'].post";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(operation + ".summary").value("Create an event"))
                .andExpect(jsonPath(operation + ".description").value(containsString("JWT subject")))
                .andExpect(jsonPath(operation + ".responses['401'].content['application/problem+json']")
                        .exists())
                .andExpect(jsonPath(operation + ".responses['403'].content['application/problem+json']")
                        .exists())
                .andExpect(jsonPath(operation + ".responses['201']").exists())
                .andExpect(jsonPath(operation + ".responses['201'].headers.Location")
                        .exists())
                .andExpect(jsonPath(operation + ".responses['400'].content['application/problem+json']")
                        .exists())
                .andExpect(jsonPath(operation + ".responses['200']").doesNotExist());
    }

    @Test
    void shouldDocumentGetEventContract() throws Exception {
        var operation = "$.paths['/api/v1/events/{eventId}'].get";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(operation + ".summary").value("Get an event by ID"))
                .andExpect(jsonPath(operation + ".responses['200']").exists())
                .andExpect(jsonPath(operation + ".responses['400']").exists())
                .andExpect(jsonPath(operation + ".responses['404']").exists());
    }

    @Test
    void shouldDocumentEventSchemas() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.CreateEventRequest.required")
                        .value(containsInAnyOrder("organizerId", "title", "startsAt", "capacity")))
                .andExpect(jsonPath("$.components.schemas.CreateEventRequest.properties.title.maxLength")
                        .value(255))
                .andExpect(jsonPath("$.components.schemas.GetEventResponse.properties.title.maxLength")
                        .value(255))
                .andExpect(jsonPath("$.components.schemas.GetEventResponse.properties.status.enum")
                        .value(containsInAnyOrder("OPEN", "CANCELLED", "COMPLETED")))
                .andExpect(jsonPath("$.components.schemas.ProblemDetail").exists());
    }

    @Test
    void shouldExposeScalarDocumentation() throws Exception {
        mockMvc.perform(get("/docs/scalar.js")).andExpect(status().isOk());
        mockMvc.perform(get("/docs"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("/v3/api-docs")));
    }

    @Test
    void shouldDocumentParticipantRegistrationOperation() throws Exception {
        var operation = "$.paths['/api/v1/events/{eventId}/registrations'].post";
        var conflictExamples = operation + ".responses['409'].content['application/problem+json'].examples";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(operation + ".requestBody").exists())
                .andExpect(jsonPath(operation + ".responses['201']").exists())
                .andExpect(jsonPath(operation + ".responses['201'].headers.Location")
                        .exists())
                .andExpect(jsonPath(operation + ".responses['400']").exists())
                .andExpect(jsonPath(operation + ".responses['404']").exists())
                .andExpect(jsonPath(operation + ".responses['409']").exists())
                .andExpect(jsonPath(conflictExamples + "['Event already started'].value.reason")
                        .value("EVENT_ALREADY_STARTED"))
                .andExpect(jsonPath(conflictExamples + "['Event not open']").exists())
                .andExpect(jsonPath(conflictExamples + "['Duplicate registration']")
                        .exists())
                .andExpect(jsonPath(conflictExamples + "['Capacity reached']").exists())
                .andExpect(jsonPath(conflictExamples + "['Waitlist priority']").exists());
    }

    @Test
    void shouldDocumentRegistrationCancellationOperation() throws Exception {
        var operation = "$.paths['/api/v1/events/{eventId}/registrations/{registrationId}'].delete";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(operation + ".responses['204']").exists())
                .andExpect(jsonPath(operation + ".responses['400']").exists())
                .andExpect(jsonPath(operation + ".description").value(containsString("cross-event")))
                .andExpect(jsonPath(operation + ".responses['404']").exists())
                .andExpect(jsonPath(operation + ".responses['409']").exists());
    }

    @Test
    void shouldDocumentWaitlistEnrollmentOperation() throws Exception {

        var operation = "$.paths['/api/v1/events/{eventId}/waitlist'].post";
        var conflictExamples = operation + ".responses['409'].content['application/problem+json'].examples";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(operation + ".requestBody").exists())
                .andExpect(jsonPath(operation + ".responses['201']").exists())
                .andExpect(jsonPath(operation + ".responses['201'].headers.Location")
                        .exists())
                .andExpect(jsonPath(operation + ".responses['400']").exists())
                .andExpect(jsonPath(operation + ".responses['404']").exists())
                .andExpect(jsonPath(operation + ".responses['409']").exists())
                .andExpect(jsonPath(conflictExamples + "['Event already started'].value.reason")
                        .value("EVENT_ALREADY_STARTED"))
                .andExpect(jsonPath(conflictExamples + "['Event not open']").exists())
                .andExpect(jsonPath(conflictExamples + "['Capacity available']").exists())
                .andExpect(jsonPath(conflictExamples + "['Duplicate registration']")
                        .exists())
                .andExpect(jsonPath(conflictExamples + "['Duplicate waitlist entry']")
                        .exists());
    }

    @Test
    void shouldDocumentWaitlistWithdrawalOperation() throws Exception {

        var operation = "$.paths['/api/v1/events/{eventId}/waitlist/{entryId}'].delete";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(operation + ".responses['204']").exists())
                .andExpect(jsonPath(operation + ".responses['400']").exists())
                .andExpect(jsonPath(operation + ".description").value(containsString("cross-event")))
                .andExpect(jsonPath(operation + ".responses['404']").exists())
                .andExpect(jsonPath(operation + ".responses['409']").exists());
    }

    @Test
    void shouldDocumentEventCancellationOperation() throws Exception {

        var operation = "$.paths['/api/v1/events/{eventId}/cancel'].post";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(operation + ".responses['204']").exists())
                .andExpect(jsonPath(operation + ".responses['400']").exists())
                .andExpect(jsonPath(operation + ".responses['404']").exists())
                .andExpect(jsonPath(operation + ".responses['409']").exists());
    }

    @Test
    void shouldDocumentWaitlistSchemas() throws Exception {

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.JoinWaitlistRequest.required")
                        .value(containsInAnyOrder("participantId")))
                .andExpect(jsonPath("$.components.schemas.JoinWaitlistResponse.properties.id")
                        .exists());
    }
}
