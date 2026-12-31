package io.github.zagetsus.events.registration.infrastructure.adapter.in.web;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.zagetsus.events.JwtTestConfiguration;
import io.github.zagetsus.events.infrastructure.config.JwtConfiguration;
import io.github.zagetsus.events.infrastructure.config.SecurityConfiguration;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException.Reason;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationCommand;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationUseCase;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.github.zagetsus.events.registration.domain.exception.InvalidRegistrationException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@Import({SecurityConfiguration.class, JwtConfiguration.class, JwtTestConfiguration.class})
@WebMvcTest(RegistrationController.class)
class RegistrationControllerTest {

    private static final UUID EVENT_ID = UUID.randomUUID();
    private static final UUID PARTICIPANT_ID = UUID.randomUUID();
    private static final UUID REGISTRATION_ID = UUID.randomUUID();

    private static final String ENDPOINT = "/api/v1/events/{eventId}/registrations";

    private static final String REQUEST_BODY = """
            {
                "participantId": "%s"
            }
            """.formatted(PARTICIPANT_ID);

    private static final String CANCELLATION_ENDPOINT = ENDPOINT + "/{registrationId}";

    private final RequestPostProcessor actor = jwt().jwt(token -> token.subject(PARTICIPANT_ID.toString()))
            .authorities(new SimpleGrantedAuthority("ROLE_PARTICIPANT"));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RegisterParticipantUseCase registerParticipantUseCase;

    @MockitoBean
    private CancelRegistrationUseCase cancelRegistrationUseCase;

    @Test
    void shouldRegisterParticipant() throws Exception {
        var command = new RegisterParticipantCommand(EVENT_ID, PARTICIPANT_ID);

        when(registerParticipantUseCase.execute(command)).thenReturn(REGISTRATION_ID);

        mockMvc.perform(validRequest())
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(
                        header().string("Location", "/api/v1/events/" + EVENT_ID + "/registrations/" + REGISTRATION_ID))
                .andExpect(jsonPath("$.id").value(REGISTRATION_ID.toString()));

        verify(registerParticipantUseCase).execute(command);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"participantId\":null}", "{\"participantId\":\"invalid-id\"}"})
    void shouldRejectInvalidRequestBody(String requestBody) throws Exception {
        mockMvc.perform(post(ENDPOINT, EVENT_ID)
                        .with(actor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(registerParticipantUseCase);
    }

    @Test
    void shouldRejectInvalidEventIdentifier() throws Exception {
        mockMvc.perform(post(ENDPOINT, "invalid-id")
                        .with(actor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(registerParticipantUseCase);
    }

    @Test
    void shouldReturnNotFoundWhenEventDoesNotExist() throws Exception {
        when(registerParticipantUseCase.execute(new RegisterParticipantCommand(EVENT_ID, PARTICIPANT_ID)))
                .thenThrow(new RegistrationRejectedException(Reason.EVENT_NOT_FOUND, "Event not found: " + EVENT_ID));

        mockMvc.perform(validRequest())
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Event not found"))
                .andExpect(jsonPath("$.reason").value("EVENT_NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Event not found: " + EVENT_ID));
    }

    @ParameterizedTest
    @CsvSource({
        "EVENT_ALREADY_STARTED,Event has already started",
        "EVENT_NOT_OPEN,Event is not open for registrations",
        "DUPLICATE_REGISTRATION,Participant already has a confirmed registration",
        "CAPACITY_REACHED,Event capacity has been reached",
        "WAITLIST_PRIORITY,Waiting participants have priority"
    })
    void shouldReturnConflictWhenRegistrationIsRejected(Reason reason, String detail) throws Exception {
        when(registerParticipantUseCase.execute(new RegisterParticipantCommand(EVENT_ID, PARTICIPANT_ID)))
                .thenThrow(new RegistrationRejectedException(reason, detail));

        mockMvc.perform(validRequest())
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Registration rejected"))
                .andExpect(jsonPath("$.reason").value(reason.name()))
                .andExpect(jsonPath("$.detail").value(detail));
    }

    @Test
    void shouldReturnBadRequestWhenRegistrationIsInvalid() throws Exception {
        when(registerParticipantUseCase.execute(new RegisterParticipantCommand(EVENT_ID, PARTICIPANT_ID)))
                .thenThrow(new InvalidRegistrationException("Invalid registration data"));

        mockMvc.perform(validRequest())
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Invalid registration"))
                .andExpect(jsonPath("$.detail").value("Invalid registration data"));
    }

    @Test
    void shouldCancelRegistration() throws Exception {
        mockMvc.perform(delete(CANCELLATION_ENDPOINT, EVENT_ID, REGISTRATION_ID).with(actor))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(cancelRegistrationUseCase)
                .execute(new CancelRegistrationCommand(EVENT_ID, REGISTRATION_ID, PARTICIPANT_ID));
    }

    @Test
    void shouldRejectInvalidRegistrationIdentifier() throws Exception {
        mockMvc.perform(delete(CANCELLATION_ENDPOINT, EVENT_ID, "invalid-id").with(actor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(cancelRegistrationUseCase);
    }

    @ParameterizedTest
    @CsvSource({"EVENT_NOT_FOUND,Event not found", "REGISTRATION_NOT_FOUND,Registration not found"})
    void shouldReturnNotFoundWhenCancellingRegistration(Reason reason, String title) throws Exception {
        doThrow(new RegistrationRejectedException(reason, title))
                .when(cancelRegistrationUseCase)
                .execute(new CancelRegistrationCommand(EVENT_ID, REGISTRATION_ID, PARTICIPANT_ID));

        mockMvc.perform(delete(CANCELLATION_ENDPOINT, EVENT_ID, REGISTRATION_ID).with(actor))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.reason").value(reason.name()));
    }

    @Test
    void shouldReturnConflictWhenCancellationIsNotAllowed() throws Exception {
        doThrow(new RegistrationRejectedException(
                        Reason.CANCELLATION_NOT_ALLOWED, "Registration cancellation is not allowed"))
                .when(cancelRegistrationUseCase)
                .execute(new CancelRegistrationCommand(EVENT_ID, REGISTRATION_ID, PARTICIPANT_ID));

        mockMvc.perform(delete(CANCELLATION_ENDPOINT, EVENT_ID, REGISTRATION_ID).with(actor))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.reason").value("CANCELLATION_NOT_ALLOWED"));
    }

    private MockHttpServletRequestBuilder validRequest() {
        return post(ENDPOINT, EVENT_ID)
                .with(actor)
                .contentType(MediaType.APPLICATION_JSON)
                .content(REQUEST_BODY);
    }
}
