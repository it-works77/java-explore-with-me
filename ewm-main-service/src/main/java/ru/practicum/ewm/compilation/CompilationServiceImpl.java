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
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CompilationServiceImpl implements CompilationService {
    private static final int STATS_BATCH_SIZE = 50;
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

        return mapDtos(compilations, true);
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
        return mapDtos(List.of(compilation), publishedOnly).getFirst();
    }

    private List<CompilationResponseDto> mapDtos(List<Compilation> compilations, boolean publishedOnly) {
        if (compilations.isEmpty()) {
            return List.of();
        }

        List<Long> compilationIds = compilations.stream()
                .map(Compilation::getId)
                .toList();
        List<Compilation> withEvents = compilationRepository.findAllByIdWithEvents(compilationIds);
        Map<Long, Compilation> byId = withEvents.stream()
                .collect(Collectors.toMap(Compilation::getId,
                        compilation -> compilation, (first, second) -> first));

        // Фильтруем события до сбора id, чтобы не считать счётчики и просмотры для скрытых событий
        Map<Long, List<Event>> eventsByCompilation = compilations.stream()
                .collect(Collectors.toMap(
                        Compilation::getId,
                        compilation -> filterEvents(byId.getOrDefault(compilation.getId(), compilation), publishedOnly),
                        (first, second) -> first));

        List<Long> eventIds = eventsByCompilation.values().stream()
                .flatMap(List::stream)
                .map(Event::getId)
                .distinct()
                .toList();

        Map<Long, Long> confirmedRequests = getConfirmedCounts(eventIds);
        Map<Long, Long> views = getViews(eventIds);

        return compilations.stream()
                .map(compilation -> CompilationMapper.mapToCompilationResponseDto(
                        compilation,
                        eventsByCompilation.getOrDefault(compilation.getId(), List.of()),
                        confirmedRequests,
                        views))
                .toList();
    }

    private List<Event> filterEvents(Compilation compilation, boolean publishedOnly) {
        Collection<Event> events = compilation.getEvents();
        if (events == null) {
            return List.of();
        }
        return events.stream()
                .filter(event -> !publishedOnly || event.getState() == EventState.PUBLISHED)
                .toList();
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

        Map<String, Long> viewsByUri = new HashMap<>();
        LocalDateTime end = LocalDateTime.now();
        for (int from = 0; from < uris.size(); from += STATS_BATCH_SIZE) {
            List<String> batch = uris.subList(from, Math.min(from + STATS_BATCH_SIZE, uris.size()));
            try {
                List<StatsResponseDto> stats = statsClient.getStats(GetStatsRequestDto.builder()
                        .start(STATS_START)
                        .end(end)
                        .uris(batch)
                        .unique(true)
                        .build());
                stats.stream()
                        .filter(stat -> STATS_APP_NAME.equals(stat.getApp()))
                        .forEach(stat -> viewsByUri.merge(
                                stat.getUri(),
                                stat.getHits() == null ? 0L : stat.getHits(),
                                Long::sum));
            } catch (StatsClientException ex) {
                log.warn("Failed to get stats for compilation events batch {}-{}: {}",
                        from, from + batch.size(), ex.getMessage());
            }
        }

        return eventIds.stream()
                .collect(Collectors.toMap(
                        eventId -> eventId,
                        eventId -> viewsByUri.getOrDefault(EVENTS_PATH + "/" + eventId, 0L)));
    }
}
