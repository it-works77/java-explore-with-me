package ru.practicum.ewm.event;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.common.exception.EntityUpdateForbiddenException;
import ru.practicum.ewm.event.dto.CreateEventRequestDto;
import ru.practicum.ewm.event.dto.EventFullResponseDto;
import ru.practicum.ewm.event.dto.EventShortResponseDto;
import ru.practicum.ewm.request.RequestService;
import ru.practicum.ewm.request.dto.EventRequestStatusUpdateRequestDto;
import ru.practicum.ewm.request.dto.EventRequestStatusUpdateResultDto;
import ru.practicum.ewm.request.dto.ParticipationRequestResponseDto;
import ru.practicum.ewm.request.model.RequestStatus;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = EventPrivateController.class)
class EventPrivateControllerTest {

    private static final String VALID_BODY = "{\"title\":\"Concert\","
            + "\"annotation\":\"Long enough annotation text\","
            + "\"description\":\"Long enough description text\","
            + "\"category\":1,"
            + "\"eventDate\":\"2026-12-31 15:10:05\","
            + "\"location\":{\"lat\":55.75,\"lon\":37.62},"
            + "\"paid\":true,\"participantLimit\":5,\"requestModeration\":false}";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private EventService eventService;

    @MockBean
    private RequestService requestService;

    @Test
    void add_validBody_returns201() throws Exception {
        when(eventService.add(eq(1L), any(CreateEventRequestDto.class)))
                .thenReturn(EventFullResponseDto.builder().id(10L).title("Concert").build());

        mockMvc.perform(post("/users/1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.title").value("Concert"));
    }

    @Test
    void add_shortTitle_returns400() throws Exception {
        mockMvc.perform(post("/users/1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("Concert", "ab")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]", containsString("Field: title")));

        verify(eventService, never()).add(any(), any());
    }

    @Test
    void add_pastEventDate_returns400() throws Exception {
        mockMvc.perform(post("/users/1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("2026-12-31 15:10:05", "2020-01-01 00:00:00")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]", containsString("Field: eventDate")));

        verify(eventService, never()).add(any(), any());
    }

    @Test
    void update_pastEventDate_returns400() throws Exception {
        mockMvc.perform(patch("/users/1/events/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventDate\":\"2020-01-01 00:00:00\"}"))
                .andExpect(status().isBadRequest());

        verify(eventService, never()).update(any(), any(), any());
    }

    @Test
    void add_missingLocation_returns400() throws Exception {
        mockMvc.perform(post("/users/1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("\"location\":{\"lat\":55.75,\"lon\":37.62},", "")))
                .andExpect(status().isBadRequest());

        verify(eventService, never()).add(any(), any());
    }

    @Test
    void add_nonNumericUserId_returns400() throws Exception {
        mockMvc.perform(post("/users/abc/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isBadRequest());

        verify(eventService, never()).add(any(), any());
    }

    @Test
    void getAll_withoutParams_usesDefaults() throws Exception {
        when(eventService.getAllWithPagination(1L, 0, 10)).thenReturn(List.of());

        mockMvc.perform(get("/users/1/events"))
                .andExpect(status().isOk());

        verify(eventService).getAllWithPagination(1L, 0, 10);
    }

    @Test
    void getAll_withExplicitParams_passesThem() throws Exception {
        when(eventService.getAllWithPagination(1L, 5, 2))
                .thenReturn(List.of(EventShortResponseDto.builder().id(6L).title("E6").build()));

        mockMvc.perform(get("/users/1/events").param("from", "5").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("E6"));

        verify(eventService).getAllWithPagination(1L, 5, 2);
    }

    @Test
    void getAll_negativeFrom_returns400() throws Exception {
        mockMvc.perform(get("/users/1/events").param("from", "-1"))
                .andExpect(status().isBadRequest());

        verify(eventService, never()).getAllWithPagination(any(), anyInt(), anyInt());
    }

    @Test
    void getAll_zeroSize_returns400() throws Exception {
        mockMvc.perform(get("/users/1/events").param("size", "0"))
                .andExpect(status().isBadRequest());

        verify(eventService, never()).getAllWithPagination(any(), anyInt(), anyInt());
    }

    @Test
    void get_existingEvent_returns200() throws Exception {
        when(eventService.get(1L, 2L)).thenReturn(EventFullResponseDto.builder().id(2L).build());

        mockMvc.perform(get("/users/1/events/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2));
    }

    @Test
    void get_missingEvent_returns404() throws Exception {
        when(eventService.get(1L, 999L)).thenThrow(new EntityNotFoundException("not found"));

        mockMvc.perform(get("/users/1/events/999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void update_validBody_returns200() throws Exception {
        when(eventService.update(eq(1L), eq(2L), any()))
                .thenReturn(EventFullResponseDto.builder().id(2L).title("Renamed").build());

        mockMvc.perform(patch("/users/1/events/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Renamed\",\"stateAction\":\"CANCEL_REVIEW\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Renamed"));
    }

    @Test
    void update_invalidTitle_returns400() throws Exception {
        mockMvc.perform(patch("/users/1/events/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"ab\"}"))
                .andExpect(status().isBadRequest());

        verify(eventService, never()).update(any(), any(), any());
    }

    @Test
    void update_serviceForbidden_returns409() throws Exception {
        when(eventService.update(eq(1L), eq(2L), any()))
                .thenThrow(new EntityUpdateForbiddenException("forbidden"));

        mockMvc.perform(patch("/users/1/events/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Renamed\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void get_unexpectedException_returns500WithoutInternals() throws Exception {
        when(eventService.get(1L, 2L))
                .thenThrow(new IllegalStateException("secret internals: jdbc:postgresql://db"));

        mockMvc.perform(get("/users/1/events/2"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("Внутренняя ошибка сервера"))
                .andExpect(content().string(not(containsString("secret internals"))));
    }

    @Test
    void getEventParticipants_returnsRequests() throws Exception {
        when(requestService.getEventParticipants(1L, 2L)).thenReturn(List.of(requestResponse()));

        mockMvc.perform(get("/users/1/events/2/requests"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(3))
                .andExpect(jsonPath("$[0].status").value("PENDING"));

        verify(requestService).getEventParticipants(1L, 2L);
    }

    @Test
    void updateRequestStatus_returnsResult() throws Exception {
        when(requestService.updateRequestStatus(eq(1L), eq(2L), any(EventRequestStatusUpdateRequestDto.class)))
                .thenReturn(EventRequestStatusUpdateResultDto.builder()
                        .confirmedRequests(List.of(requestResponse()))
                        .rejectedRequests(List.of())
                        .build());

        mockMvc.perform(patch("/users/1/events/2/requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestIds\":[3],\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedRequests.length()").value(1))
                .andExpect(jsonPath("$.rejectedRequests.length()").value(0));

        verify(requestService).updateRequestStatus(eq(1L), eq(2L), any(EventRequestStatusUpdateRequestDto.class));
    }

    @Test
    void updateRequestStatus_emptyRequestIds_returns400() throws Exception {
        mockMvc.perform(patch("/users/1/events/2/requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestIds\":[],\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isBadRequest());

        verify(requestService, never()).updateRequestStatus(any(), any(), any());
    }

    @Test
    void updateRequestStatus_missingStatus_returns400() throws Exception {
        mockMvc.perform(patch("/users/1/events/2/requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestIds\":[3]}"))
                .andExpect(status().isBadRequest());

        verify(requestService, never()).updateRequestStatus(any(), any(), any());
    }

    @Test
    void updateRequestStatus_serviceConflict_returns409() throws Exception {
        when(requestService.updateRequestStatus(eq(1L), eq(2L), any(EventRequestStatusUpdateRequestDto.class)))
                .thenThrow(new EntityUpdateForbiddenException("limit reached"));

        mockMvc.perform(patch("/users/1/events/2/requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestIds\":[3],\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isConflict());
    }

    private ParticipationRequestResponseDto requestResponse() {
        return ParticipationRequestResponseDto.builder()
                .id(3L)
                .event(2L)
                .requester(5L)
                .status(RequestStatus.PENDING)
                .created(LocalDateTime.of(2026, 11, 28, 12, 30, 0))
                .build();
    }
}
