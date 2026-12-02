package ru.practicum.ewm.request;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.common.exception.EntityUpdateForbiddenException;
import ru.practicum.ewm.request.dto.ParticipationRequestResponseDto;
import ru.practicum.ewm.request.model.RequestStatus;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = RequestController.class)
class RequestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private RequestService requestService;

    @Test
    void create_validParams_returns201() throws Exception {
        when(requestService.create(1L, 5L)).thenReturn(response(RequestStatus.PENDING));

        mockMvc.perform(post("/users/1/requests").param("eventId", "5"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.event").value(5))
                .andExpect(jsonPath("$.requester").value(1))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.created").value("2026-11-28 12:30:00"));

        verify(requestService).create(1L, 5L);
    }

    @Test
    void create_missingEventId_returns400() throws Exception {
        mockMvc.perform(post("/users/1/requests"))
                .andExpect(status().isBadRequest());

        verify(requestService, never()).create(any(), any());
    }

    @Test
    void create_nonPositiveEventId_returns400() throws Exception {
        mockMvc.perform(post("/users/1/requests").param("eventId", "0"))
                .andExpect(status().isBadRequest());

        verify(requestService, never()).create(any(), any());
    }

    @Test
    void create_nonPositiveUserId_returns400() throws Exception {
        mockMvc.perform(post("/users/0/requests").param("eventId", "5"))
                .andExpect(status().isBadRequest());

        verify(requestService, never()).create(any(), any());
    }

    @Test
    void create_nonNumericEventId_returns400() throws Exception {
        mockMvc.perform(post("/users/1/requests").param("eventId", "abc"))
                .andExpect(status().isBadRequest());

        verify(requestService, never()).create(any(), any());
    }

    @Test
    void create_businessConflict_returns409() throws Exception {
        when(requestService.create(1L, 5L))
                .thenThrow(new EntityUpdateForbiddenException("Достигнут лимит запросов"));

        mockMvc.perform(post("/users/1/requests").param("eventId", "5"))
                .andExpect(status().isConflict());
    }

    @Test
    void create_lockConflict_returns409WithRetryMessage() throws Exception {
        when(requestService.create(1L, 5L))
                .thenThrow(new PessimisticLockingFailureException("lock timeout"));

        mockMvc.perform(post("/users/1/requests").param("eventId", "5"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("CONFLICT"))
                .andExpect(jsonPath("$.message", containsString("Повторите запрос позже")));
    }

    @Test
    void create_missingEvent_returns404() throws Exception {
        when(requestService.create(1L, 999L))
                .thenThrow(new EntityNotFoundException("Событие не найдено"));

        mockMvc.perform(post("/users/1/requests").param("eventId", "999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getAll_returnsRequests() throws Exception {
        when(requestService.getAll(1L)).thenReturn(List.of(response(RequestStatus.PENDING)));

        mockMvc.perform(get("/users/1/requests"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(3))
                .andExpect(jsonPath("$[0].status").value("PENDING"));

        verify(requestService).getAll(1L);
    }

    @Test
    void getAll_missingUser_returns404() throws Exception {
        when(requestService.getAll(999L)).thenThrow(new EntityNotFoundException("Пользователь не найден"));

        mockMvc.perform(get("/users/999/requests"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getAll_unexpectedException_returns500WithoutInternals() throws Exception {
        when(requestService.getAll(1L)).thenThrow(new IllegalStateException("secret internals"));

        mockMvc.perform(get("/users/1/requests"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value("INTERNAL_SERVER_ERROR"))
                .andExpect(content().string(not(containsString("secret internals"))));
    }

    @Test
    void cancel_returns200WithCanceledStatus() throws Exception {
        when(requestService.cancel(1L, 3L)).thenReturn(response(RequestStatus.CANCELED));

        mockMvc.perform(patch("/users/1/requests/3/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.status").value("CANCELED"));

        verify(requestService).cancel(1L, 3L);
    }

    @Test
    void cancel_missingRequest_returns404() throws Exception {
        when(requestService.cancel(1L, 999L)).thenThrow(new EntityNotFoundException("Запрос не найден"));

        mockMvc.perform(patch("/users/1/requests/999/cancel"))
                .andExpect(status().isNotFound());
    }

    @Test
    void cancel_nonPositiveRequestId_returns400() throws Exception {
        mockMvc.perform(patch("/users/1/requests/0/cancel"))
                .andExpect(status().isBadRequest());

        verify(requestService, never()).cancel(any(), any());
    }

    @Test
    void cancel_withPostMethod_returns405() throws Exception {
        mockMvc.perform(post("/users/1/requests/3/cancel"))
                .andExpect(status().isMethodNotAllowed());
    }

    private ParticipationRequestResponseDto response(RequestStatus status) {
        return ParticipationRequestResponseDto.builder()
                .id(3L)
                .event(5L)
                .requester(1L)
                .status(status)
                .created(LocalDateTime.of(2026, 11, 28, 12, 30, 0))
                .build();
    }
}
