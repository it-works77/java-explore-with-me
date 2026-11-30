package ru.practicum.ewm.request;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import ru.practicum.ewm.category.model.Category;
import ru.practicum.ewm.category.repository.CategoryRepository;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.common.exception.EntityUpdateForbiddenException;
import ru.practicum.ewm.compilation.repository.CompilationRepository;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.model.EventState;
import ru.practicum.ewm.event.repository.EventRepository;
import ru.practicum.ewm.request.dto.EventRequestStatusUpdateRequestDto;
import ru.practicum.ewm.request.dto.EventRequestStatusUpdateResultDto;
import ru.practicum.ewm.request.dto.ParticipationRequestResponseDto;
import ru.practicum.ewm.request.model.Request;
import ru.practicum.ewm.request.model.RequestStatus;
import ru.practicum.ewm.request.model.RequestStatusUpdateAction;
import ru.practicum.ewm.request.repository.RequestRepository;
import ru.practicum.ewm.user.model.User;
import ru.practicum.ewm.user.repository.UserRepository;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class RequestServiceImplIntegrationTest {

    @Autowired
    private RequestService requestService;

    @Autowired
    private RequestRepository requestRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CompilationRepository compilationRepository;

    private User initiator;
    private User requester;
    private User another;
    private Category category;

    @BeforeEach
    void setUp() {
        clearDatabase();
        initiator = saveUser("Initiator", "initiator@mail.ru");
        requester = saveUser("Requester", "requester@mail.ru");
        another = saveUser("Another", "another@mail.ru");
        category = categoryRepository.save(Category.builder().name("Concert").build());
    }

    @AfterEach
    void tearDown() {
        clearDatabase();
    }

    @Test
    void create_publishedEventWithModeration_createsPendingRequest() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 10);

        ParticipationRequestResponseDto result = requestService.create(requester.getId(), event.getId());

        assertThat(result.getId()).isNotNull();
        assertThat(result.getEvent()).isEqualTo(event.getId());
        assertThat(result.getRequester()).isEqualTo(requester.getId());
        assertThat(result.getStatus()).isEqualTo(RequestStatus.PENDING);
        assertThat(result.getCreated()).isNotNull();

        Request saved = requestRepository.findById(result.getId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(RequestStatus.PENDING);
        assertThat(saved.getCreated()).isNotNull();
    }

    @Test
    void create_zeroParticipantLimit_createsConfirmedRequest() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 0);

        ParticipationRequestResponseDto result = requestService.create(requester.getId(), event.getId());

        assertThat(result.getStatus()).isEqualTo(RequestStatus.CONFIRMED);
        assertThat(requestRepository.findById(result.getId()).orElseThrow().getStatus())
                .isEqualTo(RequestStatus.CONFIRMED);
    }

    @Test
    void create_publishedEventWithoutModeration_createsConfirmedRequest() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, false, 0);

        ParticipationRequestResponseDto result = requestService.create(requester.getId(), event.getId());

        assertThat(result.getStatus()).isEqualTo(RequestStatus.CONFIRMED);
        assertThat(requestRepository.findById(result.getId()).orElseThrow().getStatus())
                .isEqualTo(RequestStatus.CONFIRMED);
    }

    @Test
    void create_ownEvent_throwsConflict() {
        Event ownEvent = saveEvent(requester, EventState.PUBLISHED, true, 0);

        assertThrows(EntityUpdateForbiddenException.class,
                () -> requestService.create(requester.getId(), ownEvent.getId()));
        assertThat(requestRepository.findAll()).isEmpty();
    }

    @Test
    void create_notPublishedEvent_throwsConflict() {
        Event pending = saveEvent(initiator, EventState.PENDING, true, 0);

        assertThrows(EntityUpdateForbiddenException.class,
                () -> requestService.create(requester.getId(), pending.getId()));
        assertThat(requestRepository.findAll()).isEmpty();
    }

    @Test
    void create_duplicateRequest_throwsConflict() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 0);
        requestService.create(requester.getId(), event.getId());

        assertThrows(EntityUpdateForbiddenException.class,
                () -> requestService.create(requester.getId(), event.getId()));
        assertThat(requestRepository.findAll()).hasSize(1);
    }

    @Test
    void create_afterCancel_createsNewRequest() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 10);
        ParticipationRequestResponseDto canceled = requestService.create(requester.getId(), event.getId());
        requestService.cancel(requester.getId(), canceled.getId());

        ParticipationRequestResponseDto createdAgain =
                requestService.create(requester.getId(), event.getId());

        assertThat(createdAgain.getId()).isNotEqualTo(canceled.getId());
        assertThat(createdAgain.getStatus()).isEqualTo(RequestStatus.PENDING);
        assertThat(requestRepository.findAll()).hasSize(2);
        assertThat(requestRepository.findById(canceled.getId()).orElseThrow().getStatus())
                .isEqualTo(RequestStatus.CANCELED);
    }

    @Test
    void create_limitReached_throwsConflict() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, false, 1);
        requestService.create(requester.getId(), event.getId());

        assertThrows(EntityUpdateForbiddenException.class,
                () -> requestService.create(another.getId(), event.getId()));
        assertThat(requestRepository.countByEventIdAndStatus(event.getId(), RequestStatus.CONFIRMED))
                .isEqualTo(1);
    }

    @Test
    void create_limitNotReached_createsRequest() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, false, 2);
        requestService.create(requester.getId(), event.getId());

        ParticipationRequestResponseDto second = requestService.create(another.getId(), event.getId());

        assertThat(second.getStatus()).isEqualTo(RequestStatus.CONFIRMED);
        assertThat(requestRepository.countByEventIdAndStatus(event.getId(), RequestStatus.CONFIRMED))
                .isEqualTo(2);
    }

    @Test
    void create_unlimitedEvent_ignoresConfirmedCount() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, false, 0);
        requestService.create(requester.getId(), event.getId());

        ParticipationRequestResponseDto second = requestService.create(another.getId(), event.getId());

        assertThat(second.getStatus()).isEqualTo(RequestStatus.CONFIRMED);
    }

    @Test
    void create_pendingRequestsDoNotConsumeLimit() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 1);
        requestService.create(requester.getId(), event.getId());

        ParticipationRequestResponseDto second = requestService.create(another.getId(), event.getId());

        assertThat(second.getStatus()).isEqualTo(RequestStatus.PENDING);
        assertThat(requestRepository.countByEventIdAndStatus(event.getId(), RequestStatus.CONFIRMED))
                .isZero();
    }

    @Test
    void create_confirmedRequestFreesLimitAfterCancel() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, false, 1);
        ParticipationRequestResponseDto first = requestService.create(requester.getId(), event.getId());
        requestService.cancel(requester.getId(), first.getId());

        ParticipationRequestResponseDto second = requestService.create(another.getId(), event.getId());

        assertThat(second.getStatus()).isEqualTo(RequestStatus.CONFIRMED);
    }

    @Test
    void create_unknownUser_throwsNotFound() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 0);

        assertThrows(EntityNotFoundException.class,
                () -> requestService.create(999L, event.getId()));
    }

    @Test
    void create_unknownEvent_throwsNotFound() {
        assertThrows(EntityNotFoundException.class,
                () -> requestService.create(requester.getId(), 999L));
    }

    @Test
    void cancel_ownRequest_setsCanceledInDatabase() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 0);
        ParticipationRequestResponseDto created = requestService.create(requester.getId(), event.getId());

        ParticipationRequestResponseDto canceled = requestService.cancel(requester.getId(), created.getId());

        assertThat(canceled.getStatus()).isEqualTo(RequestStatus.CANCELED);
        assertThat(requestRepository.findById(created.getId()).orElseThrow().getStatus())
                .isEqualTo(RequestStatus.CANCELED);
    }

    @Test
    void cancel_foreignRequest_throwsNotFound() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 10);
        ParticipationRequestResponseDto created = requestService.create(requester.getId(), event.getId());

        assertThrows(EntityNotFoundException.class,
                () -> requestService.cancel(another.getId(), created.getId()));
        assertThat(requestRepository.findById(created.getId()).orElseThrow().getStatus())
                .isEqualTo(RequestStatus.PENDING);
    }

    @Test
    void cancel_unknownRequest_throwsNotFound() {
        assertThrows(EntityNotFoundException.class,
                () -> requestService.cancel(requester.getId(), 999L));
    }

    @Test
    void cancel_alreadyCanceled_returnsCanceledWithoutError() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 0);
        ParticipationRequestResponseDto created = requestService.create(requester.getId(), event.getId());
        requestService.cancel(requester.getId(), created.getId());

        ParticipationRequestResponseDto canceledAgain =
                requestService.cancel(requester.getId(), created.getId());

        assertThat(canceledAgain.getStatus()).isEqualTo(RequestStatus.CANCELED);
    }

    @Test
    void getAll_returnsOnlyCurrentUserRequests() {
        Event first = saveEvent(initiator, EventState.PUBLISHED, true, 0);
        Event second = saveEvent(initiator, EventState.PUBLISHED, true, 0);
        Event third = saveEvent(initiator, EventState.PUBLISHED, true, 0);
        requestService.create(requester.getId(), first.getId());
        requestService.create(requester.getId(), second.getId());
        requestService.create(another.getId(), third.getId());

        List<ParticipationRequestResponseDto> requesterRequests = requestService.getAll(requester.getId());
        List<ParticipationRequestResponseDto> anotherRequests = requestService.getAll(another.getId());

        assertThat(requesterRequests)
                .extracting(ParticipationRequestResponseDto::getEvent)
                .containsExactlyInAnyOrder(first.getId(), second.getId());
        assertThat(anotherRequests)
                .extracting(ParticipationRequestResponseDto::getEvent)
                .containsExactly(third.getId());
    }

    @Test
    void getAll_noRequests_returnsEmptyList() {
        assertThat(requestService.getAll(requester.getId())).isEmpty();
    }

    @Test
    void getAll_afterCancelAndNewRequest_returnsBothRequests() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 10);
        ParticipationRequestResponseDto canceled = requestService.create(requester.getId(), event.getId());
        requestService.cancel(requester.getId(), canceled.getId());
        requestService.create(requester.getId(), event.getId());

        assertThat(requestService.getAll(requester.getId()))
                .extracting(ParticipationRequestResponseDto::getStatus)
                .containsExactlyInAnyOrder(RequestStatus.CANCELED, RequestStatus.PENDING);
    }

    @Test
    void getAll_unknownUser_throwsNotFound() {
        assertThrows(EntityNotFoundException.class, () -> requestService.getAll(999L));
    }

    @Test
    void getEventParticipants_returnsOnlyRequestsOfEvent() {
        Event first = saveEvent(initiator, EventState.PUBLISHED, true, 0);
        Event second = saveEvent(initiator, EventState.PUBLISHED, true, 0);
        requestService.create(requester.getId(), first.getId());
        requestService.create(another.getId(), first.getId());
        requestService.create(requester.getId(), second.getId());

        List<ParticipationRequestResponseDto> result =
                requestService.getEventParticipants(initiator.getId(), first.getId());

        assertThat(result).hasSize(2);
        assertThat(result).extracting(ParticipationRequestResponseDto::getEvent)
                .containsExactly(first.getId(), first.getId());
        assertThat(result).extracting(ParticipationRequestResponseDto::getRequester)
                .containsExactlyInAnyOrder(requester.getId(), another.getId());
    }

    @Test
    void getEventParticipants_noRequests_returnsEmptyList() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 0);

        assertThat(requestService.getEventParticipants(initiator.getId(), event.getId())).isEmpty();
    }

    @Test
    void getEventParticipants_foreignEvent_throwsNotFound() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 0);

        assertThrows(EntityNotFoundException.class,
                () -> requestService.getEventParticipants(another.getId(), event.getId()));
    }

    @Test
    void getEventParticipants_unknownEvent_throwsNotFound() {
        assertThrows(EntityNotFoundException.class,
                () -> requestService.getEventParticipants(initiator.getId(), 999L));
    }

    @Test
    void updateRequestStatus_confirmPending_confirmsIt() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 10);
        ParticipationRequestResponseDto created = requestService.create(requester.getId(), event.getId());

        EventRequestStatusUpdateResultDto result = requestService.updateRequestStatus(
                initiator.getId(), event.getId(), updateRequest(List.of(created.getId()), RequestStatusUpdateAction.CONFIRMED));

        assertThat(result.getConfirmedRequests()).extracting(ParticipationRequestResponseDto::getId)
                .containsExactly(created.getId());
        assertThat(result.getRejectedRequests()).isEmpty();
        assertThat(requestRepository.findById(created.getId()).orElseThrow().getStatus())
                .isEqualTo(RequestStatus.CONFIRMED);
    }

    @Test
    void updateRequestStatus_rejectPending_rejectsIt() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 10);
        ParticipationRequestResponseDto created = requestService.create(requester.getId(), event.getId());

        EventRequestStatusUpdateResultDto result = requestService.updateRequestStatus(
                initiator.getId(), event.getId(), updateRequest(List.of(created.getId()), RequestStatusUpdateAction.REJECTED));

        assertThat(result.getConfirmedRequests()).isEmpty();
        assertThat(result.getRejectedRequests()).extracting(ParticipationRequestResponseDto::getId)
                .containsExactly(created.getId());
        assertThat(requestRepository.findById(created.getId()).orElseThrow().getStatus())
                .isEqualTo(RequestStatus.REJECTED);
    }

    @Test
    void updateRequestStatus_nonPendingRequest_throwsConflict() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 10);
        ParticipationRequestResponseDto created = requestService.create(requester.getId(), event.getId());
        requestService.updateRequestStatus(initiator.getId(), event.getId(),
                updateRequest(List.of(created.getId()), RequestStatusUpdateAction.CONFIRMED));

        assertThrows(EntityUpdateForbiddenException.class, () -> requestService.updateRequestStatus(
                initiator.getId(), event.getId(),
                updateRequest(List.of(created.getId()), RequestStatusUpdateAction.CONFIRMED)));
    }

    @Test
    void updateRequestStatus_limitAlreadyReached_throwsConflict() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, false, 1);
        requestService.create(requester.getId(), event.getId());
        Request pending = requestRepository.save(Request.builder()
                .event(event)
                .requester(another)
                .status(RequestStatus.PENDING)
                .build());

        assertThrows(EntityUpdateForbiddenException.class, () -> requestService.updateRequestStatus(
                initiator.getId(), event.getId(),
                updateRequest(List.of(pending.getId()), RequestStatusUpdateAction.CONFIRMED)));
    }

    @Test
    void updateRequestStatus_lastPlace_rejectsRemainingPending() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 2);
        User third = saveUser("Third", "third@mail.ru");
        ParticipationRequestResponseDto first = requestService.create(requester.getId(), event.getId());
        ParticipationRequestResponseDto second = requestService.create(another.getId(), event.getId());
        ParticipationRequestResponseDto excess = requestService.create(third.getId(), event.getId());

        EventRequestStatusUpdateResultDto result = requestService.updateRequestStatus(
                initiator.getId(), event.getId(),
                updateRequest(List.of(first.getId(), second.getId()), RequestStatusUpdateAction.CONFIRMED));

        assertThat(result.getConfirmedRequests()).hasSize(2);
        assertThat(result.getRejectedRequests()).extracting(ParticipationRequestResponseDto::getId)
                .containsExactly(excess.getId());
        assertThat(requestRepository.findById(excess.getId()).orElseThrow().getStatus())
                .isEqualTo(RequestStatus.REJECTED);
        assertThat(requestRepository.countByEventIdAndStatus(event.getId(), RequestStatus.CONFIRMED))
                .isEqualTo(2);
    }

    @Test
    void updateRequestStatus_withSpareCapacity_confirmsAllSelected() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 10);
        ParticipationRequestResponseDto first = requestService.create(requester.getId(), event.getId());
        ParticipationRequestResponseDto second = requestService.create(another.getId(), event.getId());

        EventRequestStatusUpdateResultDto result = requestService.updateRequestStatus(
                initiator.getId(), event.getId(),
                updateRequest(List.of(first.getId(), second.getId()), RequestStatusUpdateAction.CONFIRMED));

        assertThat(result.getConfirmedRequests()).hasSize(2);
        assertThat(result.getRejectedRequests()).isEmpty();
    }

    @Test
    void updateRequestStatus_requestOfAnotherEvent_throwsNotFound() {
        Event first = saveEvent(initiator, EventState.PUBLISHED, true, 0);
        Event second = saveEvent(initiator, EventState.PUBLISHED, true, 0);
        ParticipationRequestResponseDto request = requestService.create(requester.getId(), second.getId());

        assertThrows(EntityNotFoundException.class, () -> requestService.updateRequestStatus(
                initiator.getId(), first.getId(),
                updateRequest(List.of(request.getId()), RequestStatusUpdateAction.CONFIRMED)));
    }

    @Test
    void updateRequestStatus_foreignEvent_throwsNotFound() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 0);
        ParticipationRequestResponseDto created = requestService.create(requester.getId(), event.getId());

        assertThrows(EntityNotFoundException.class, () -> requestService.updateRequestStatus(
                another.getId(), event.getId(),
                updateRequest(List.of(created.getId()), RequestStatusUpdateAction.CONFIRMED)));
    }

    @Test
    void updateRequestStatus_emptyIds_throwsBadRequest() {
        Event event = saveEvent(initiator, EventState.PUBLISHED, true, 0);

        assertThrows(ru.practicum.ewm.common.exception.IllegalRequestParamException.class,
                () -> requestService.updateRequestStatus(
                        initiator.getId(), event.getId(),
                        updateRequest(List.of(), RequestStatusUpdateAction.CONFIRMED)));
    }

    private EventRequestStatusUpdateRequestDto updateRequest(List<Long> ids, RequestStatusUpdateAction action) {
        return EventRequestStatusUpdateRequestDto.builder()
                .requestIds(ids)
                .status(action)
                .build();
    }

    private User saveUser(String name, String email) {
        return userRepository.save(User.builder().name(name).email(email).build());
    }

    private Event saveEvent(User eventInitiator, EventState state, boolean requestModeration,
                            int participantLimit) {
        return eventRepository.save(Event.builder()
                .title("Concert")
                .annotation("Достаточно длинная аннотация события")
                .description("Достаточно длинное описание события для теста")
                .category(category)
                .initiator(eventInitiator)
                .eventDate(LocalDateTime.now().plusDays(7))
                .latitude(55.75)
                .longitude(37.62)
                .paid(false)
                .participantLimit(participantLimit)
                .requestModeration(requestModeration)
                .state(state)
                .publishedOn(state == EventState.PUBLISHED ? LocalDateTime.now() : null)
                .build());
    }

    private void clearDatabase() {
        compilationRepository.deleteAll();
        requestRepository.deleteAll();
        eventRepository.deleteAll();
        categoryRepository.deleteAll();
        userRepository.deleteAll();
    }
}
