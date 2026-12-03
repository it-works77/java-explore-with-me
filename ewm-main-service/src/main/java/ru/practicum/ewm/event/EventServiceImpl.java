package ru.practicum.ewm.event;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.ewm.category.model.Category;
import ru.practicum.ewm.category.repository.CategoryRepository;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.common.exception.EntityUpdateForbiddenException;
import ru.practicum.ewm.common.exception.IllegalRequestParamException;
import ru.practicum.ewm.event.dto.*;
import ru.practicum.ewm.event.mapper.EventMapper;
import ru.practicum.ewm.event.model.AdminStateAction;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.model.EventSortType;
import ru.practicum.ewm.event.model.EventState;
import ru.practicum.ewm.event.model.UserStateAction;
import ru.practicum.ewm.event.repository.EventProjection;
import ru.practicum.ewm.event.repository.EventRepository;
import ru.practicum.ewm.event.repository.EventSpecifications;
import ru.practicum.ewm.request.model.RequestStatus;
import ru.practicum.ewm.request.repository.RequestCountProjection;
import ru.practicum.ewm.request.repository.RequestRepository;
import ru.practicum.ewm.user.model.User;
import ru.practicum.ewm.user.repository.UserRepository;
import ru.practicum.stats.client.StatsClient;
import ru.practicum.stats.client.exception.StatsClientException;
import ru.practicum.stats.dto.GetStatsRequestDto;
import ru.practicum.stats.dto.SaveStatsRequestDto;
import ru.practicum.stats.dto.StatsResponseDto;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EventServiceImpl implements EventService {
    private static final int MIN_HOURS_BEFORE_EVENT_DATE = 2;
    private static final int MIN_ADMIN_HOURS_BEFORE_EVENT_DATE = 1;
    private static final String STATS_APP_NAME = "ewm-main-service";
    private static final String EVENTS_PATH = "/events";
    private static final LocalDateTime STATS_START = LocalDateTime.of(1970, 1, 1, 0, 0);
    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final RequestRepository requestRepository;
    private final StatsClient statsClient;

    @PersistenceContext
    private EntityManager entityManager;

    // User
    @Override
    @Transactional
    public EventFullResponseDto add(Long userId, CreateEventRequestDto dto) {
        log.info("Add event {} for user id={}", dto, userId);
        User user = userRepository.findById(userId).orElseThrow(
                () -> new EntityNotFoundException("Пользователь не найден по id=%s".formatted(userId)));
        Category category = categoryRepository.findById(dto.getCategory()).orElseThrow(
                () -> new EntityNotFoundException("Категория не найдена по id=%s".formatted(dto.getCategory())));

        // дата и время на которые намечено событие не может быть раньше, чем через два часа от текущего момента
        if (dto.getEventDate().isBefore(LocalDateTime.now().plusHours(MIN_HOURS_BEFORE_EVENT_DATE))) {
            throw new EntityUpdateForbiddenException("Дата и время на которые намечено событие " +
                    "не может быть раньше, чем через два часа от текущего момента");
        }

        Event event = EventMapper.mapCreateEventRequestDtoToEvent(dto, category, user);
        Event saved = eventRepository.save(event);
        log.debug("Event saved: {}", saved);
        return EventMapper.mapEventToEventFullResponseDto(saved, 0L, 0L);
    }

    @Override
    @Transactional(readOnly = true)
    public EventFullResponseDto get(Long userId, Long eventId) {
        log.info("Get event id={} for user id={}", eventId, userId);

        Event event = eventRepository.findById(eventId).orElseThrow(
                () -> new EntityNotFoundException("Событие не найдено по id=%s".formatted(eventId)));
        if (!event.getInitiator().getId().equals(userId)) {
            throw new EntityNotFoundException("У пользователя id=%s нет события id=%s".formatted(userId, eventId));
        }

        log.debug("Event for user id={} found: {}", userId, event);
        return EventMapper.mapEventToEventFullResponseDto(event,
                getConfirmedCount(eventId), getViewsForEventId(eventId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<EventShortResponseDto> getAllWithPagination(Long userId, int offset, int size) {
        log.info("Get all events for user id={} with pagination: offset={}, size={}", userId, offset, size);
        List<EventProjection> eventProjections = eventRepository.findAll(userId, offset, size);
        List<Long> eventIds = eventProjections.stream()
                .map(EventProjection::getId)
                .toList();
        Map<Long, Long> confirmedRequests = getConfirmedCounts(eventIds);
        Map<Long, Long> views = getViewsForEventIds(eventIds);

        return eventProjections.stream()
                .map(projection -> EventMapper.mapEventProjectionToEventShortResponseDto(
                        projection,
                        confirmedRequests.getOrDefault(projection.getId(), 0L),
                        views.getOrDefault(projection.getId(), 0L)))
                .toList();
    }

    @Override
    @Transactional
    public EventFullResponseDto update(Long userId, Long eventId, UpdateEventUserRequestDto dto) {
        log.info("Update event id={} for user id={}", eventId, userId);
        Event existingEvent = eventRepository.findByIdForUpdate(eventId).orElseThrow(
                () -> new EntityNotFoundException("Событие не найдено по id=%s".formatted(eventId)));
        if (!existingEvent.getInitiator().getId().equals(userId)) {
            throw new EntityNotFoundException("У пользователя id=%s нет события id=%s".formatted(userId, eventId));
        }

        // изменить можно только отмененные события или события в состоянии ожидания модерации
        // (Ожидается код ошибки 409)
        if (existingEvent.getState() != EventState.CANCELED && existingEvent.getState() != EventState.PENDING) {
            throw new EntityUpdateForbiddenException("Событие не может быть изменено: " +
                    "можно только отмененные события или события в состоянии ожидания модерации");
        }

        Event updatedEvent = updateEventByUser(existingEvent, dto);
        // проверяем только итоговую дату и только если она передана в запросе
        if (dto.getEventDate() != null
                && updatedEvent.getEventDate().isBefore(LocalDateTime.now().plusHours(MIN_HOURS_BEFORE_EVENT_DATE))) {
            throw new EntityUpdateForbiddenException("Событие не может быть изменено: " +
                    "дата и время на которые намечено событие не может быть раньше, " +
                    "чем через %s час(а) от текущего момента".formatted(MIN_HOURS_BEFORE_EVENT_DATE));
        }
        Event saved = eventRepository.save(updatedEvent);
        log.debug("Event updated: {}", saved);
        return EventMapper.mapEventToEventFullResponseDto(saved,
                getConfirmedCount(eventId), getViewsForEventId(eventId));
    }

    // Admin
    @Override
    @Transactional(readOnly = true)
    public List<EventFullResponseDto> searchAdmin(QueryEventAdminRequestDto dto) {
        log.info("Search events by admin");
        validateRange(dto.getRangeStart(), dto.getRangeEnd());
        Specification<Event> spec = EventSpecifications.combineForAdmin(dto);

        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Event> cq = cb.createQuery(Event.class);
        Root<Event> root = cq.from(Event.class);

        // Применяем спецификацию (WHERE)
        Predicate predicate = spec.toPredicate(root, cq, cb);
        if (predicate != null) {
            cq.where(predicate);
        }

        // Сортировка по id DESC
        cq.orderBy(cb.desc(root.get("id")));

        // Произвольный offset/size через setFirstResult/setMaxResults
        int offset = dto.getFrom();
        int size = dto.getSize();

        List<Event> events = entityManager.createQuery(cq)
                .setFirstResult(offset)
                .setMaxResults(size)
                .getResultList();

        List<Long> eventIds = events.stream().map(Event::getId).toList();
        Map<Long, Long> confirmedRequests = getConfirmedCounts(eventIds);
        Map<Long, Long> views = getViewsForEventIds(eventIds);

        return events.stream()
                .map(event -> EventMapper.mapEventToEventFullResponseDto(
                        event,
                        confirmedRequests.getOrDefault(event.getId(), 0L),
                        views.getOrDefault(event.getId(), 0L)))
                .toList();
    }

    @Override
    @Transactional
    public EventFullResponseDto updateByAdmin(Long eventId, UpdateEventAdminRequestDto dto) {
        log.info("Update event id={} by admin", eventId);
        Event existingEvent = eventRepository.findByIdForUpdate(eventId).orElseThrow(
                () -> new EntityNotFoundException("Событие не найдено по id=%s".formatted(eventId)));

        Event updatedEvent = updateEventByAdmin(existingEvent, dto);

        log.debug("Event updated by admin: {}", updatedEvent);
        return EventMapper.mapEventToEventFullResponseDto(updatedEvent,
                getConfirmedCount(eventId), getViewsForEventId(eventId));
    }

    // Public
    @Override
    @Transactional(readOnly = true)
    public List<EventShortResponseDto> searchPublic(QueryEventPublicRequestDto dto,
                                                    String requestURI,
                                                    String remoteAddr) {
        log.info("Search published events");
        validatePublicQuery(dto);

        Specification<Event> spec = EventSpecifications.combineForUser(dto)
                .and(EventSpecifications.byState(EventState.PUBLISHED));
        if (dto.getRangeStart() == null) {
            spec = spec.and(EventSpecifications.byRangeStart(LocalDateTime.now()));
        }

        EventSortType sort = dto.getSort() == null ? EventSortType.EVENT_DATE : dto.getSort();
        List<Event> events = findEvents(spec, sort, dto.getFrom(), dto.getSize());
        log.debug("Events found: {}", events);

        List<Long> eventIds = events.stream().map(Event::getId).toList();
        Map<Long, Long> confirmedRequests = getConfirmedCounts(eventIds);
        Map<String, Long> views = getViews(events.stream()
                .map(event -> buildEventUri(requestURI, event.getId()))
                .toList());

        List<EventShortResponseDto> eventsDto = events.stream()
                .map(event -> EventMapper.mapEventToEventShortResponseDto(
                        event,
                        confirmedRequests.getOrDefault(event.getId(), 0L),
                        views.getOrDefault(buildEventUri(requestURI, event.getId()), 0L)))
                .toList();

        if (sort == EventSortType.VIEWS) {
            eventsDto = eventsDto.stream()
                    .sorted(Comparator.comparing(EventShortResponseDto::getViews,
                                    Comparator.nullsLast(Comparator.reverseOrder()))
                            .thenComparing(EventShortResponseDto::getEventDate))
                    .skip(dto.getFrom())
                    .limit(dto.getSize())
                    .toList();
        }

        // По спеке запрос к списку сохраняется один раз для самого эндпоинта /events
        saveHit(requestURI, remoteAddr);

        return eventsDto;
    }

    @Override
    @Transactional(readOnly = true)
    public EventFullResponseDto getPublishedEvent(Long id, String requestURI, String remoteAddr) {
        log.info("Get published event id={} from uri={} and ip={}", id, requestURI, remoteAddr);
        Event event = eventRepository.findByIdAndState(id, EventState.PUBLISHED).orElseThrow(
                () -> new EntityNotFoundException("Событие не найдено по id=%s".formatted(id)));

        long views = getViews(List.of(requestURI)).getOrDefault(requestURI, 0L);
        EventFullResponseDto eventDto = EventMapper.mapEventToEventFullResponseDto(
                event, getConfirmedCount(id), views);

        saveHit(requestURI, remoteAddr);

        return eventDto;
    }

    private List<Event> findEvents(Specification<Event> spec, EventSortType sort, int from, int size) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Event> cq = cb.createQuery(Event.class);
        Root<Event> root = cq.from(Event.class);

        // Применяем спецификацию (WHERE)
        Predicate predicate = spec.toPredicate(root, cq, cb);
        if (predicate != null) {
            cq.where(predicate);
        }
        cq.orderBy(cb.asc(root.get("eventDate")));

        TypedQuery<Event> query = entityManager.createQuery(cq);
        // views приходят из stats-service, поэтому для сортировки по ним нужна вся выборка
        if (sort != EventSortType.VIEWS) {
            query.setFirstResult(from).setMaxResults(size);
        }
        return query.getResultList();
    }

    private long getConfirmedCount(Long eventId) {
        return requestRepository.countByEventIdAndStatus(eventId, RequestStatus.CONFIRMED);
    }

    private Map<Long, Long> getConfirmedCounts(List<Long> eventIds) {
        if (eventIds.isEmpty()) {
            return Map.of();
        }
        return requestRepository.countByEventIdsAndStatus(eventIds, RequestStatus.CONFIRMED).stream()
                .collect(Collectors.toMap(RequestCountProjection::getEventId, RequestCountProjection::getCount));
    }

    private long getViewsForEventId(Long eventId) {
        String uri = buildEventUri(EVENTS_PATH, eventId);
        return getViews(List.of(uri)).getOrDefault(uri, 0L);
    }

    private Map<Long, Long> getViewsForEventIds(List<Long> eventIds) {
        if (eventIds.isEmpty()) {
            return Map.of();
        }
        Map<String, Long> viewsByUri = getViews(eventIds.stream()
                .map(eventId -> buildEventUri(EVENTS_PATH, eventId))
                .toList());
        return eventIds.stream()
                .collect(Collectors.toMap(
                        eventId -> eventId,
                        eventId -> viewsByUri.getOrDefault(buildEventUri(EVENTS_PATH, eventId), 0L)));
    }

    private Map<String, Long> getViews(List<String> uris) {
        if (uris.isEmpty()) {
            return Map.of();
        }
        try {
            List<StatsResponseDto> stats = statsClient.getStats(GetStatsRequestDto.builder()
                    .start(STATS_START)
                    .end(LocalDateTime.now())
                    .uris(uris)
                    .unique(true)
                    .build());
            return stats.stream()
                    .filter(stat -> STATS_APP_NAME.equals(stat.getApp()))
                    .collect(Collectors.toMap(StatsResponseDto::getUri,
                            stat -> stat.getHits() == null ? 0L : stat.getHits(),
                            Long::sum));
        } catch (StatsClientException ex) {
            log.warn("Failed to get stats for uris={}: {}", uris, ex.getMessage());
            return Map.of();
        }
    }

    private void saveHit(String uri, String remoteAddr) {
        try {
            statsClient.saveHit(SaveStatsRequestDto.builder()
                    .app(STATS_APP_NAME)
                    .uri(uri)
                    .ip(remoteAddr)
                    .timestamp(LocalDateTime.now())
                    .build());
        } catch (StatsClientException ex) {
            log.warn("Failed to save hit for uri={}: {}", uri, ex.getMessage());
        }
    }

    private void validatePublicQuery(QueryEventPublicRequestDto dto) {
        if (dto.getFrom() < 0) {
            throw new IllegalRequestParamException("Параметр from не может быть отрицательным");
        }
        if (dto.getSize() <= 0) {
            throw new IllegalRequestParamException("Параметр size должен быть больше 0");
        }
        validateRange(dto.getRangeStart(), dto.getRangeEnd());
    }

    private void validateRange(LocalDateTime rangeStart, LocalDateTime rangeEnd) {
        if (rangeStart != null && rangeEnd != null && rangeStart.isAfter(rangeEnd)) {
            throw new IllegalRequestParamException("rangeStart не может быть позже rangeEnd");
        }
    }

    private String buildEventUri(String requestURI, Long eventId) {
        return requestURI + "/" + eventId;
    }

    private Event updateEventByUser(Event event, UpdateEventUserRequestDto dto) {
        if (dto.getTitle() != null) {
            event.setTitle(dto.getTitle());
        }
        if (dto.getAnnotation() != null) {
            event.setAnnotation(dto.getAnnotation());
        }
        if (dto.getDescription() != null) {
            event.setDescription(dto.getDescription());
        }
        if (dto.getCategory() != null) {
            Category category = categoryRepository.findById(dto.getCategory()).orElseThrow(
                    () -> new EntityNotFoundException("Категория не найдена по id=%s".formatted(dto.getCategory())));
            event.setCategory(category);
        }
        if (dto.getEventDate() != null) {
            event.setEventDate(dto.getEventDate());
        }

        if (dto.getLocation() != null) {
            event.setLatitude(dto.getLocation().lat());
            event.setLongitude(dto.getLocation().lon());
        }

        if (dto.getPaid() != null) {
            event.setPaid(dto.getPaid());
        }
        if (dto.getParticipantLimit() != null) {
            event.setParticipantLimit(dto.getParticipantLimit());
        }
        if (dto.getRequestModeration() != null) {
            event.setRequestModeration(dto.getRequestModeration());
        }

        if (dto.getStateAction() == UserStateAction.SEND_TO_REVIEW) {
            event.setState(EventState.PENDING);
        }
        if (dto.getStateAction() == UserStateAction.CANCEL_REVIEW) {
            event.setState(EventState.CANCELED);
        }

        return event;
    }

    private Event updateEventByAdmin(Event event, UpdateEventAdminRequestDto dto) {
        if (dto.getTitle() != null) {
            event.setTitle(dto.getTitle());
        }
        if (dto.getAnnotation() != null) {
            event.setAnnotation(dto.getAnnotation());
        }
        if (dto.getDescription() != null) {
            event.setDescription(dto.getDescription());
        }
        if (dto.getCategory() != null) {
            Category category = categoryRepository.findById(dto.getCategory()).orElseThrow(
                    () -> new EntityNotFoundException("Категория не найдена по id=%s".formatted(dto.getCategory())));
            event.setCategory(category);
        }
        if (dto.getEventDate() != null) {
            if (event.getPublishedOn() != null &&
                    dto.getEventDate().isBefore(event.getPublishedOn().plusHours(MIN_ADMIN_HOURS_BEFORE_EVENT_DATE))) {
                throw new EntityUpdateForbiddenException("Событие не может быть изменено: " +
                        "дата начала события не может быть раньше, чем через %s час(а) от даты публикации"
                                .formatted(MIN_ADMIN_HOURS_BEFORE_EVENT_DATE));
            }
            event.setEventDate(dto.getEventDate());
        }

        if (dto.getLocation() != null) {
            event.setLatitude(dto.getLocation().lat());
            event.setLongitude(dto.getLocation().lon());
        }

        if (dto.getPaid() != null) {
            event.setPaid(dto.getPaid());
        }
        if (dto.getParticipantLimit() != null) {
            event.setParticipantLimit(dto.getParticipantLimit());
        }
        if (dto.getRequestModeration() != null) {
            event.setRequestModeration(dto.getRequestModeration());
        }

        // stateAction processing
        if (dto.getStateAction() != null) {
            // событие можно публиковать, только если оно в состоянии ожидания публикации (Ожидается код ошибки 409)
            if (dto.getStateAction() == AdminStateAction.PUBLISH_EVENT) {
                if (event.getState() != EventState.PENDING) {
                    throw new EntityUpdateForbiddenException("Событие не может быть опубликовано: " +
                            "можно опубликовать только события в состоянии ожидания публикации");
                }
                LocalDateTime publishedOn = LocalDateTime.now();
                // «дата начала события не ранее чем за час от даты публикации»
                if (event.getEventDate().isBefore(publishedOn.plusHours(MIN_ADMIN_HOURS_BEFORE_EVENT_DATE))) {
                    throw new EntityUpdateForbiddenException("Событие не может быть опубликовано: " +
                            "дата начала события не может быть раньше, чем через %s час(а) от даты публикации"
                                    .formatted(MIN_ADMIN_HOURS_BEFORE_EVENT_DATE));
                }
                event.setState(EventState.PUBLISHED);
                event.setPublishedOn(publishedOn);
            }
            // событие можно отклонить, только если оно еще не опубликовано (Ожидается код ошибки 409)
            if (dto.getStateAction() == AdminStateAction.REJECT_EVENT) {
                if (event.getState() == EventState.PUBLISHED) {
                    throw new EntityUpdateForbiddenException("Событие не может быть отклонено: " +
                            "можно отклонить только события, которые еще не опубликованы");
                }
                event.setState(EventState.CANCELED);
            }
        }
        return event;
    }
}
