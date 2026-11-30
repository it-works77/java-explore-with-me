package ru.practicum.ewm.event;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import ru.practicum.ewm.event.dto.EventFullResponseDto;
import ru.practicum.ewm.event.dto.LocationDto;
import ru.practicum.ewm.event.dto.QueryEventPublicRequestDto;
import ru.practicum.ewm.event.model.EventSortType;
import ru.practicum.ewm.event.model.EventState;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = EventPublicController.class)
class EventPublicControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private EventService eventService;

    @Test
    void search_withoutParams_passesNullFiltersAndDefaults() throws Exception {
        when(eventService.searchPublic(any(), anyString(), anyString())).thenReturn(List.of());

        mockMvc.perform(get("/events"))
                .andExpect(status().isOk());

        ArgumentCaptor<QueryEventPublicRequestDto> captor =
                ArgumentCaptor.forClass(QueryEventPublicRequestDto.class);
        verify(eventService).searchPublic(captor.capture(), eq("/events"), anyString());

        QueryEventPublicRequestDto dto = captor.getValue();
        assertThat(dto.getText()).isNull();
        assertThat(dto.getPaid()).isNull();
        assertThat(dto.getOnlyAvailable()).isNull();
        assertThat(dto.getSort()).isNull();
        assertThat(dto.getFrom()).isZero();
        assertThat(dto.getSize()).isEqualTo(10);
    }

    @Test
    void search_withFilters_passesThemToService() throws Exception {
        when(eventService.searchPublic(any(), anyString(), anyString())).thenReturn(List.of());

        mockMvc.perform(get("/events")
                        .param("text", "concert")
                        .param("paid", "true")
                        .param("onlyAvailable", "true")
                        .param("sort", "VIEWS")
                        .param("from", "2")
                        .param("size", "5"))
                .andExpect(status().isOk());

        ArgumentCaptor<QueryEventPublicRequestDto> captor =
                ArgumentCaptor.forClass(QueryEventPublicRequestDto.class);
        verify(eventService).searchPublic(captor.capture(), eq("/events"), anyString());

        QueryEventPublicRequestDto dto = captor.getValue();
        assertThat(dto.getText()).isEqualTo("concert");
        assertThat(dto.getPaid()).isTrue();
        assertThat(dto.getOnlyAvailable()).isTrue();
        assertThat(dto.getSort()).isEqualTo(EventSortType.VIEWS);
        assertThat(dto.getFrom()).isEqualTo(2);
        assertThat(dto.getSize()).isEqualTo(5);
    }

    @Test
    void search_negativeFrom_returns400() throws Exception {
        mockMvc.perform(get("/events").param("from", "-1"))
                .andExpect(status().isBadRequest());

        verify(eventService, never()).searchPublic(any(), anyString(), anyString());
    }

    @Test
    void search_zeroSize_returns400() throws Exception {
        mockMvc.perform(get("/events").param("size", "0"))
                .andExpect(status().isBadRequest());

        verify(eventService, never()).searchPublic(any(), anyString(), anyString());
    }

    @Test
    void search_tooLongText_returns400() throws Exception {
        mockMvc.perform(get("/events").param("text", "a".repeat(7001)))
                .andExpect(status().isBadRequest());

        verify(eventService, never()).searchPublic(any(), anyString(), anyString());
    }

    @Test
    void get_existingEvent_returnsFullDto() throws Exception {
        when(eventService.getPublishedEvent(2L, "/events/2", "127.0.0.1"))
                .thenReturn(EventFullResponseDto.builder()
                        .id(2L)
                        .title("Concert")
                        .description("Достаточно длинное описание события для теста")
                        .location(new LocationDto(55.75, 37.62))
                        .state(EventState.PUBLISHED)
                        .publishedOn(LocalDateTime.now())
                        .views(5L)
                        .build());

        mockMvc.perform(get("/events/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.description")
                        .value("Достаточно длинное описание события для теста"))
                .andExpect(jsonPath("$.location.lat").value(55.75))
                .andExpect(jsonPath("$.state").value("PUBLISHED"))
                .andExpect(jsonPath("$.publishedOn").exists())
                .andExpect(jsonPath("$.views").value(5));
    }

    @Test
    void get_doubleEventsPrefix_returns404() throws Exception {
        mockMvc.perform(get("/events/events/2"))
                .andExpect(status().isNotFound());

        verify(eventService, never()).getPublishedEvent(any(), anyString(), anyString());
    }
}
