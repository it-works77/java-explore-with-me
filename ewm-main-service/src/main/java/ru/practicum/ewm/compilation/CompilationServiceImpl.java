package ru.practicum.ewm.compilation;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.ewm.common.exception.EntityAlreadyExistsException;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.compilation.dto.CompilationResponseDto;
import ru.practicum.ewm.compilation.dto.NewCompilationRequestDto;
import ru.practicum.ewm.compilation.dto.UpdateCompilationRequestDto;
import ru.practicum.ewm.compilation.mapper.CompilationMapper;
import ru.practicum.ewm.compilation.model.Compilation;
import ru.practicum.ewm.compilation.repository.CompilationRepository;
import ru.practicum.ewm.event.dto.EventShortResponseDto;
import ru.practicum.ewm.event.mapper.EventMapper;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.model.EventState;
import ru.practicum.ewm.event.repository.EventRepository;
import ru.practicum.ewm.request.model.RequestStatus;
import ru.practicum.ewm.request.repository.RequestCountProjection;
import ru.practicum.ewm.request.repository.RequestRepository;
import ru.practicum.stats.client.StatsClient;
import ru.practicum.stats.client.exception.StatsClientException;
import ru.practicum.stats.dto.GetStatsRequestDto;
import ru.practicum.stats.dto.StatsResponseDto;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CompilationServiceImpl implements CompilationService {
    private static final String STATS_APP_NAME = "ewm-main-service";
    private static final String EVENTS_PATH = "/events";
    private static final LocalDateTime STATS_START = LocalDateTime.of(1970, 1, 1, 0, 0);
    private final CompilationRepository compilationRepository;
    private final EventRepository eventRepository;
    private final RequestRepository requestRepository;
    private final StatsClient statsClient;

    @Override
    @Transactional
    public CompilationResponseDto add(NewCompilationRequestDto dto) {
        log.info("Add compilation {}", dto);
        if (compilationRepository.existsByTitle(dto.getTitle())) {
            throw new EntityAlreadyExistsException(
                    "Подборка с названием=%s уже существует".formatted(dto.getTitle()));
        }

        Compilation compilation = Compilation.builder()
                .title(dto.getTitle())
                .pinned(Boolean.TRUE.equals(dto.getPinned()))
                .events(new LinkedHashSet<>(findEvents(dto.getEvents())))
                .build();
        Compilation saved = compilationRepository.save(compilation);
        log.debug("Compilation saved: {}", saved);
        return toDto(saved, false);
    }

    @Override
    @Transactional
    public CompilationResponseDto update(Long compId, UpdateCompilationRequestDto dto) {
        log.info("Update compilation id={}", compId);
        Compilation compilation = findCompilation(compId);

        if (dto.getTitle() != null) {
            if (!dto.getTitle().equals(compilation.getTitle())
                    && compilationRepository.existsByTitle(dto.getTitle())) {
                throw new EntityAlreadyExistsException(
                        "Подборка с названием=%s уже существует".formatted(dto.getTitle()));
            }
            compilation.setTitle(dto.getTitle());
        }
        if (dto.getPinned() != null) {
            compilation.setPinned(dto.getPinned());
        }
        if (dto.getEvents() != null) {
            compilation.getEvents().clear();
            compilation.getEvents().addAll(findEvents(dto.getEvents()));
        }

        log.debug("Compilation updated: {}", compilation);
        return toDto(compilation, false);
    }

    @Override
    @Transactional
    public void delete(Long compId) {
        log.info("Delete compilation id={}", compId);
        compilationRepository.delete(findCompilation(compId));
    }

    @Override
    @Transactional(readOnly = true)
    public CompilationResponseDto getById(Long compId) {
        log.info("Get compilation id={}", compId);
        // публичная подборка показывает только опубликованные события
        return toDto(findCompilation(compId), true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompilationResponseDto> getAll(Boolean pinned, int from, int size) {
        log.info("Get compilations with pinned={}, from={}, size={}", pinned, from, size);
        List<Compilation> compilations = pinned == null
                ? compilationRepository.findAllWithPagination(from, size)
                : compilationRepository.findAllByPinnedWithPagination(pinned, from, size);

        return compilations.stream()
                .map(compilation -> toDto(compilation, true))
                .toList();
    }

    private Compilation findCompilation(Long compId) {
        return compilationRepository.findById(compId).orElseThrow(() ->
                new EntityNotFoundException("Подборка не найдена по id=%s".formatted(compId)));
    }

    private List<Event> findEvents(List<Long> eventIds) {
        if (eventIds == null || eventIds.isEmpty()) {
            return List.of();
        }
        List<Long> ids = eventIds.stream().distinct().toList();
        List<Event> events = eventRepository.findAllById(ids);
        if (events.size() != ids.size()) {
            throw new EntityNotFoundException("Событие не найдено для подборки");
        }
        return events;
    }

    private CompilationResponseDto toDto(Compilation compilation, boolean publishedOnly) {
        List<Event> events = compilation.getEvents().stream()
                .filter(event -> !publishedOnly || event.getState() == EventState.PUBLISHED)
                .toList();
        List<Long> eventIds = events.stream().map(Event::getId).toList();
        Map<Long, Long> confirmedRequests = getConfirmedCounts(eventIds);
        Map<Long, Long> views = getViews(eventIds);

        List<EventShortResponseDto> eventDtos = events.stream()
                .map(event -> EventMapper.mapEventToEventShortResponseDto(
                        event,
                        confirmedRequests.getOrDefault(event.getId(), 0L),
                        views.getOrDefault(event.getId(), 0L)))
                .toList();

        return CompilationMapper.mapToCompilationResponseDto(compilation, eventDtos);
    }

    private Map<Long, Long> getConfirmedCounts(List<Long> eventIds) {
        if (eventIds.isEmpty()) {
            return Map.of();
        }
        return requestRepository.countByEventIdsAndStatus(eventIds, RequestStatus.CONFIRMED).stream()
                .collect(Collectors.toMap(RequestCountProjection::getEventId, RequestCountProjection::getCount));
    }

    private Map<Long, Long> getViews(List<Long> eventIds) {
        if (eventIds.isEmpty()) {
            return Map.of();
        }
        List<String> uris = eventIds.stream()
                .map(eventId -> EVENTS_PATH + "/" + eventId)
                .toList();
        try {
            List<StatsResponseDto> stats = statsClient.getStats(GetStatsRequestDto.builder()
                    .start(STATS_START)
                    .end(LocalDateTime.now())
                    .uris(uris)
                    .unique(true)
                    .build());
            Map<String, Long> viewsByUri = stats.stream()
                    .filter(stat -> STATS_APP_NAME.equals(stat.getApp()))
                    .collect(Collectors.toMap(StatsResponseDto::getUri,
                            stat -> stat.getHits() == null ? 0L : stat.getHits(),
                            Long::sum));
            return eventIds.stream()
                    .collect(Collectors.toMap(
                            eventId -> eventId,
                            eventId -> viewsByUri.getOrDefault(EVENTS_PATH + "/" + eventId, 0L)));
        } catch (StatsClientException ex) {
            log.warn("Failed to get stats for compilation events: {}", ex.getMessage());
            return Map.of();
        }
    }
}
