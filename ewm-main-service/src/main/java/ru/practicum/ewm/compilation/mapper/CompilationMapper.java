package ru.practicum.ewm.compilation.mapper;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import ru.practicum.ewm.compilation.dto.CompilationResponseDto;
import ru.practicum.ewm.compilation.model.Compilation;
import ru.practicum.ewm.event.dto.EventShortResponseDto;
import ru.practicum.ewm.event.mapper.EventMapper;
import ru.practicum.ewm.event.model.Event;

import java.util.Collection;
import java.util.List;
import java.util.Map;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class CompilationMapper {
    public static CompilationResponseDto mapToCompilationResponseDto(Compilation compilation,
                                                                     List<EventShortResponseDto> events) {
        return CompilationResponseDto.builder()
                .id(compilation.getId())
                .title(compilation.getTitle())
                .pinned(compilation.isPinned())
                .events(events)
                .build();
    }

    public static CompilationResponseDto mapToCompilationResponseDto(Compilation compilation,
                                                                     Collection<Event> events,
                                                                     Map<Long, Long> confirmedRequests,
                                                                     Map<Long, Long> views) {
        List<EventShortResponseDto> eventDtos = events == null
                ? List.of()
                : events.stream()
                .map(event -> EventMapper.mapEventToEventShortResponseDto(
                        event,
                        confirmedRequests.getOrDefault(event.getId(), 0L),
                        views.getOrDefault(event.getId(), 0L)))
                .toList();

        return mapToCompilationResponseDto(compilation, eventDtos);
    }
}
