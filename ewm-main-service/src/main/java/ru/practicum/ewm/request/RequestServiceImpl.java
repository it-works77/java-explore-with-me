package ru.practicum.ewm.request;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.ewm.common.exception.EntityAlreadyExistsException;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.common.exception.EntityUpdateForbiddenException;
import ru.practicum.ewm.common.exception.IllegalRequestParamException;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.model.EventState;
import ru.practicum.ewm.event.repository.EventRepository;
import ru.practicum.ewm.request.dto.EventRequestStatusUpdateRequestDto;
import ru.practicum.ewm.request.dto.EventRequestStatusUpdateResultDto;
import ru.practicum.ewm.request.dto.ParticipationRequestResponseDto;
import ru.practicum.ewm.request.mapper.RequestMapper;
import ru.practicum.ewm.request.model.Request;
import ru.practicum.ewm.request.model.RequestStatus;
import ru.practicum.ewm.request.model.RequestStatusUpdateAction;
import ru.practicum.ewm.request.repository.RequestRepository;
import ru.practicum.ewm.user.model.User;
import ru.practicum.ewm.user.repository.UserRepository;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RequestServiceImpl implements RequestService {
    private final RequestRepository requestRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional
    public ParticipationRequestResponseDto create(Long userId, Long eventId) {
        log.info("Creating request for user {} and event {}", userId, eventId);
        User user = userRepository.findById(userId).orElseThrow(() ->
                new EntityNotFoundException("Пользователь не найден по id=%s".formatted(userId)));

        Event event = eventRepository.findByIdForUpdate(eventId).orElseThrow(() ->
                new EntityNotFoundException("Событие не найдено по id=%s".formatted(eventId)));

        // инициатор события не может добавить запрос на участие в своём событии (409)
        if (event.getInitiator().getId().equals(userId)) {
            log.info("User {} cannot add request to own event {}", userId, eventId);
            throw new EntityUpdateForbiddenException(
                    "Пользователь с id=%d не может добавить запрос на участие в своём событии с id=%d"
                            .formatted(userId, eventId));
        }

        // нельзя участвовать в неопубликованном событии (409)
        if (event.getState() != EventState.PUBLISHED) {
            log.info("Event {} is not published", eventId);
            throw new EntityUpdateForbiddenException(
                    "Событие с id=%d не опубликовано".formatted(eventId));
        }

        // нельзя добавить повторный запрос, пока предыдущий не отменён (409).
        if (requestRepository.existsByEventIdAndRequesterId(
                eventId, userId)) {
            log.info("Requests already exists for user {} and event {}. Can't create new one", userId, eventId);
            throw new EntityAlreadyExistsException(
                    "Запрос на участие в событии с id=%d уже существует".formatted(eventId));
        }

        // если у события достигнут лимит подтверждённых заявок - вернуть 409

        if (event.getParticipantLimit() > 0) {
            long confirmedRequests = requestRepository.countByEventIdAndStatus(eventId, RequestStatus.CONFIRMED);
            log.debug("Confirmed requests for event {} is {}", eventId, confirmedRequests);

            if (confirmedRequests >= event.getParticipantLimit()) {
                log.info("Event {} has reached participant limit", eventId);
                throw new EntityUpdateForbiddenException(
                        "Достигнут лимит запросов на участие в событии с id=%d".formatted(eventId));
            }
        }

        // если лимит равен 0 или пре-модерация отключена, заявка сразу подтверждается
        Request request = Request.builder()
                .event(event)
                .requester(user)
                .status(event.getParticipantLimit() == 0 || !event.isRequestModeration()
                        ? RequestStatus.CONFIRMED
                        : RequestStatus.PENDING)
                .build();
        requestRepository.save(request);
        return RequestMapper.mapRequestToParticipationRequestResponseDto(request);
    }

    @Override
    @Transactional
    public ParticipationRequestResponseDto cancel(Long userId, Long requestId) {
        log.info("Canceling request {} for user {}", requestId, userId);
        // найти id события по id запроса и пользователю запроса
        Long eventId = requestRepository.findEventIdByIdAndRequesterId(requestId, userId).orElseThrow(() ->
                new EntityNotFoundException("Запрос на участие не найден по id=%s".formatted(requestId)));

        // lock на то же событие
        eventRepository.findByIdForUpdate(eventId).orElseThrow(() ->
                new EntityNotFoundException("Событие не найдено по id=%s".formatted(eventId)));

        // читаем запрос, связанный с этим событием
        Request request = requestRepository.findByIdAndRequesterId(requestId, userId).orElseThrow(() ->
                new EntityNotFoundException("Запрос на участие не найден по id=%s".formatted(requestId)));

        // Пока lock не снят, не будет выполнено
        request.setStatus(RequestStatus.CANCELED);
        return RequestMapper.mapRequestToParticipationRequestResponseDto(request);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ParticipationRequestResponseDto> getAll(Long userId) {
        log.info("Getting all requests for user {}", userId);
        if (!userRepository.existsById(userId)) {
            throw new EntityNotFoundException("Пользователь не найден по id=%s".formatted(userId));
        }

        List<Request> requests = requestRepository.findAllByRequesterId(userId);
        log.debug("Found {} requests for user {}", requests.size(), userId);
        return requests.stream()
                .map(RequestMapper::mapRequestToParticipationRequestResponseDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ParticipationRequestResponseDto> getEventParticipants(Long userId, Long eventId) {
        log.info("Getting requests for event {} of user {}", eventId, userId);
        getEventOwnedBy(userId, eventId);

        return requestRepository.findAllByEventId(eventId).stream()
                .map(RequestMapper::mapRequestToParticipationRequestResponseDto)
                .toList();
    }

    @Override
    @Transactional
    public EventRequestStatusUpdateResultDto updateRequestStatus(Long userId, Long eventId,
                                                                 EventRequestStatusUpdateRequestDto dto) {
        log.info("Updating request statuses for event {} of user {}", eventId, userId);
        if (dto.getStatus() == null) {
            throw new IllegalRequestParamException("Статус заявки не указан");
        }
        if (dto.getRequestIds() == null || dto.getRequestIds().isEmpty()) {
            throw new IllegalRequestParamException("Список заявок пуст");
        }

        Event event = getEventOwnedByForUpdate(userId, eventId);
        List<Long> requestIds = dto.getRequestIds().stream().distinct().toList();
        List<Request> requests = requestRepository.findByIdInAndEventId(requestIds, eventId);
        if (requests.size() != requestIds.size()) {
            throw new EntityNotFoundException(
                    "Не все заявки найдены для события с id=%s".formatted(eventId));
        }

        // статус можно изменить только у заявок в состоянии ожидания (409)
        if (requests.stream().anyMatch(request -> request.getStatus() != RequestStatus.PENDING)) {
            throw new EntityUpdateForbiddenException(
                    "Изменить статус можно только у заявок в состоянии ожидания");
        }

        // если у события достигнут лимит подтверждённых заявок - вернуть 409
        List<Request> confirmed = new ArrayList<>();
        List<Request> rejected = new ArrayList<>();

        if (dto.getStatus() == RequestStatusUpdateAction.CONFIRMED) {
            long participantLimit = event.getParticipantLimit();
            long confirmedCount = requestRepository.countByEventIdAndStatus(eventId, RequestStatus.CONFIRMED);
            if (participantLimit > 0 && confirmedCount >= participantLimit) {
                throw new EntityUpdateForbiddenException(
                        "Достигнут лимит запросов на участие в событии с id=%d".formatted(eventId));
            }

            for (Request request : requests) {
                if (participantLimit == 0 || confirmedCount < participantLimit) {
                    request.setStatus(RequestStatus.CONFIRMED);
                    confirmedCount++;
                    confirmed.add(request);
                } else {
                    request.setStatus(RequestStatus.REJECTED);
                    rejected.add(request);
                }
            }

            // если лимит исчерпан, все оставшиеся неподтверждённые заявки отклоняются
            if (participantLimit > 0 && confirmedCount >= participantLimit) {
                for (Request pending : requestRepository.findAllByEventIdAndStatus(eventId, RequestStatus.PENDING)) {
                    pending.setStatus(RequestStatus.REJECTED);
                    rejected.add(pending);
                }
            }
        } else {
            for (Request request : requests) {
                request.setStatus(RequestStatus.REJECTED);
                rejected.add(request);
            }
        }

        return EventRequestStatusUpdateResultDto.builder()
                .confirmedRequests(confirmed.stream()
                        .map(RequestMapper::mapRequestToParticipationRequestResponseDto)
                        .toList())
                .rejectedRequests(rejected.stream()
                        .map(RequestMapper::mapRequestToParticipationRequestResponseDto)
                        .toList())
                .build();
    }

    private Event getEventOwnedBy(Long userId, Long eventId) {
        Event event = eventRepository.findById(eventId).orElseThrow(() ->
                new EntityNotFoundException("Событие не найдено по id=%s".formatted(eventId)));
        if (!event.getInitiator().getId().equals(userId)) {
            throw new EntityNotFoundException(
                    "У пользователя id=%s нет события id=%s".formatted(userId, eventId));
        }
        return event;
    }

    private Event getEventOwnedByForUpdate(Long userId, Long eventId) {
        Event event = eventRepository.findByIdForUpdate(eventId).orElseThrow(() ->
                new EntityNotFoundException("Событие не найдено по id=%s".formatted(eventId)));
        if (!event.getInitiator().getId().equals(userId)) {
            throw new EntityNotFoundException(
                    "У пользователя id=%s нет события id=%s".formatted(userId, eventId));
        }
        return event;
    }
}
