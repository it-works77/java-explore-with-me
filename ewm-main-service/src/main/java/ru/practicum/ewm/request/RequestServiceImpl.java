package ru.practicum.ewm.request;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.common.exception.EntityUpdateForbiddenException;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.model.EventState;
import ru.practicum.ewm.event.repository.EventRepository;
import ru.practicum.ewm.request.dto.ParticipationRequestResponseDto;
import ru.practicum.ewm.request.mapper.RequestMapper;
import ru.practicum.ewm.request.model.Request;
import ru.practicum.ewm.request.model.RequestStatus;
import ru.practicum.ewm.request.repository.RequestRepository;
import ru.practicum.ewm.user.model.User;
import ru.practicum.ewm.user.repository.UserRepository;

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

        Event event = eventRepository.findById(eventId).orElseThrow(() ->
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

        // нельзя добавить повторный запрос, пока предыдущий не отменён (409)
        if (requestRepository.existsByEventIdAndRequesterIdAndStatusNot(
                eventId, userId, RequestStatus.CANCELED)) {
            log.info("Active request already exists for user {} and event {}", userId, eventId);
            throw new EntityUpdateForbiddenException(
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

        // если пре-модерация отключена, заявка сразу подтверждается
        Request request = Request.builder()
                .event(event)
                .requester(user)
                .status(event.isRequestModeration() ? RequestStatus.PENDING : RequestStatus.CONFIRMED)
                .build();
        requestRepository.save(request);
        return RequestMapper.mapRequestToParticipationRequestResponseDto(request);
    }

    @Override
    @Transactional
    public ParticipationRequestResponseDto cancel(Long userId, Long requestId) {
        log.info("Canceling request {} for user {}", requestId, userId);
        Request request = requestRepository.findByIdAndRequesterId(requestId, userId).orElseThrow(() ->
                new EntityNotFoundException("Запрос на участие не найден по id=%s".formatted(requestId)));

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
}
