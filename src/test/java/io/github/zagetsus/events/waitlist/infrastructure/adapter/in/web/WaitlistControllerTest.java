package io.github.zagetsus.events.waitlist.infrastructure.adapter.in.web;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.zagetsus.events.JwtTestConfiguration;
import io.github.zagetsus.events.infrastructure.config.JwtConfiguration;
import io.github.zagetsus.events.infrastructure.config.SecurityConfiguration;
import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException;
import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException.Reason;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistUseCase;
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
@WebMvcTest(WaitlistController.class)
class WaitlistControllerTest {

    private static final UUID EVENT_ID = UUID.randomUUID();
    private static final UUID PARTICIPANT_ID = UUID.randomUUID();
    private static final UUID ENTRY_ID = UUID.randomUUID();

    private static final String ENDPOINT = "/api/v1/events/{eventId}/waitlist";
    private static final String WITHDRAWAL_ENDPOINT = ENDPOINT + "/{entryId}";

    private static final String REQUEST_BODY = """
            {
                "participantId": "%s"
            }
            """.formatted(PARTICIPANT_ID);

    private final RequestPostProcessor actor = jwt().jwt(token -> token.subject(PARTICIPANT_ID.toString()))
            .authorities(new SimpleGrantedAuthority("ROLE_PARTICIPANT"));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JoinWaitlistUseCase joinWaitlistUseCase;

    @MockitoBean
    private WithdrawWaitlistUseCase withdrawWaitlistUseCase;

    @Test
    void shouldJoinWaitlist() throws Exception {
        var command = new JoinWaitlistCommand(EVENT_ID, PARTICIPANT_ID);

        when(joinWaitlistUseCase.execute(command)).thenReturn(ENTRY_ID);

        mockMvc.perform(validRequest())
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string("Location", "/api/v1/events/" + EVENT_ID + "/waitlist/" + ENTRY_ID))
                .andExpect(jsonPath("$.id").value(ENTRY_ID.toString()));

        verify(joinWaitlistUseCase).execute(command);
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

        verifyNoInteractions(joinWaitlistUseCase);
    }

    @Test
    void shouldRejectInvalidEventIdentifier() throws Exception {

        mockMvc.perform(post(ENDPOINT, "invalid-id")
                        .with(actor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(joinWaitlistUseCase);
    }

    @Test
    void shouldReturnNotFoundWhenEventDoesNotExist() throws Exception {

        when(joinWaitlistUseCase.execute(new JoinWaitlistCommand(EVENT_ID, PARTICIPANT_ID)))
                .thenThrow(new WaitlistRejectedException(Reason.EVENT_NOT_FOUND, "Event not found"));

        mockMvc.perform(validRequest())
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Event not found"))
                .andExpect(jsonPath("$.reason").value("EVENT_NOT_FOUND"));
    }

    @ParameterizedTest
    @CsvSource({
        "EVENT_ALREADY_STARTED,Event has already started",
        "EVENT_NOT_OPEN,Event is not open",
        "CAPACITY_AVAILABLE,Event still has available capacity",
        "DUPLICATE_REGISTRATION,Participant already has a confirmed registration",
        "DUPLICATE_WAITLIST_ENTRY,Participant is already waiting"
    })
    void shouldReturnConflictWhenEnrollmentIsRejected(Reason reason, String detail) throws Exception {

        when(joinWaitlistUseCase.execute(new JoinWaitlistCommand(EVENT_ID, PARTICIPANT_ID)))
                .thenThrow(new WaitlistRejectedException(reason, detail));

        mockMvc.perform(validRequest())
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Waitlist rejected"))
                .andExpect(jsonPath("$.reason").value(reason.name()))
                .andExpect(jsonPath("$.detail").value(detail));
    }

    @Test
    void shouldWithdrawFromWaitlist() throws Exception {

        mockMvc.perform(delete(WITHDRAWAL_ENDPOINT, EVENT_ID, ENTRY_ID).with(actor))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(withdrawWaitlistUseCase).execute(new WithdrawWaitlistCommand(EVENT_ID, ENTRY_ID, PARTICIPANT_ID));
    }

    @Test
    void shouldRejectInvalidWaitlistEntryIdentifier() throws Exception {

        mockMvc.perform(delete(WITHDRAWAL_ENDPOINT, EVENT_ID, "invalid-id").with(actor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(withdrawWaitlistUseCase);
    }

    @ParameterizedTest
    @CsvSource({"EVENT_NOT_FOUND,Event not found", "WAITLIST_ENTRY_NOT_FOUND,Waitlist entry not found"})
    void shouldReturnNotFoundWhenWithdrawing(Reason reason, String title) throws Exception {

        doThrow(new WaitlistRejectedException(reason, title))
                .when(withdrawWaitlistUseCase)
                .execute(new WithdrawWaitlistCommand(EVENT_ID, ENTRY_ID, PARTICIPANT_ID));

        mockMvc.perform(delete(WITHDRAWAL_ENDPOINT, EVENT_ID, ENTRY_ID).with(actor))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.reason").value(reason.name()));
    }

    @Test
    void shouldReturnConflictWhenWithdrawalIsNotAllowed() throws Exception {

        doThrow(new WaitlistRejectedException(Reason.WITHDRAWAL_NOT_ALLOWED, "Only waiting entries can be withdrawn"))
                .when(withdrawWaitlistUseCase)
                .execute(new WithdrawWaitlistCommand(EVENT_ID, ENTRY_ID, PARTICIPANT_ID));

        mockMvc.perform(delete(WITHDRAWAL_ENDPOINT, EVENT_ID, ENTRY_ID).with(actor))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.reason").value("WITHDRAWAL_NOT_ALLOWED"));
    }

    private MockHttpServletRequestBuilder validRequest() {
        return post(ENDPOINT, EVENT_ID)
                .with(actor)
                .contentType(MediaType.APPLICATION_JSON)
                .content(REQUEST_BODY);
    }
}
