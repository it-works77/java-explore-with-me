package ru.practicum.ewm.compilation;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import ru.practicum.ewm.category.model.Category;
import ru.practicum.ewm.category.repository.CategoryRepository;
import ru.practicum.ewm.common.exception.EntityAlreadyExistsException;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.compilation.dto.CompilationResponseDto;
import ru.practicum.ewm.compilation.dto.NewCompilationRequestDto;
import ru.practicum.ewm.compilation.dto.UpdateCompilationRequestDto;
import ru.practicum.ewm.compilation.repository.CompilationRepository;
import ru.practicum.ewm.event.dto.EventShortResponseDto;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.model.EventState;
import ru.practicum.ewm.event.repository.EventRepository;
import ru.practicum.ewm.request.model.Request;
import ru.practicum.ewm.request.model.RequestStatus;
import ru.practicum.ewm.request.repository.RequestRepository;
import ru.practicum.ewm.user.model.User;
import ru.practicum.ewm.user.repository.UserRepository;
import ru.practicum.stats.client.StatsClient;
import ru.practicum.stats.client.exception.StatsClientException;
import ru.practicum.stats.dto.StatsResponseDto;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class CompilationServiceImplIntegrationTest {

    @Autowired
    private CompilationService compilationService;

    @Autowired
    private CompilationRepository compilationRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private RequestRepository requestRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private UserRepository userRepository;

    @MockBean
    private StatsClient statsClient;

    private User initiator;
    private User requester;
    private Category category;

    @BeforeEach
    void setUp() {
        clearDatabase();
        initiator = userRepository.save(User.builder().name("Ivan").email("ivan@mail.ru").build());
        requester = userRepository.save(User.builder().name("Petr").email("petr@mail.ru").build());
        category = categoryRepository.save(Category.builder().name("Concert").build());
        when(statsClient.getStats(any())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        clearDatabase();
    }

    @Test
    void add_withoutEvents_createsCompilationWithDefaults() {
        CompilationResponseDto created = compilationService.add(newDto("Летние концерты", null, null));

        assertThat(created.getId()).isNotNull();
        assertThat(created.getTitle()).isEqualTo("Летние концерты");
        assertThat(created.isPinned()).isFalse();
        assertThat(created.getEvents()).isEmpty();
    }

    @Test
    void add_withEventsAndPinned_returnsEvents() {
        Event first = saveEvent("First", EventState.PUBLISHED);
        Event second = saveEvent("Second", EventState.PUBLISHED);

        CompilationResponseDto created = compilationService.add(
                newDto("Подборка", List.of(first.getId(), second.getId()), true));

        assertThat(created.isPinned()).isTrue();
        assertThat(created.getEvents()).extracting(EventShortResponseDto::getId)
                .containsExactlyInAnyOrder(first.getId(), second.getId());
    }

    @Test
    void add_duplicateTitle_throwsAlreadyExists() {
        compilationService.add(newDto("Подборка", null, null));

        assertThrows(EntityAlreadyExistsException.class,
                () -> compilationService.add(newDto("Подборка", null, null)));
        assertThat(compilationRepository.count()).isEqualTo(1);
    }

    @Test
    void add_unknownEvent_throwsNotFound() {
        assertThrows(EntityNotFoundException.class,
                () -> compilationService.add(newDto("Подборка", List.of(999L), null)));
        assertThat(compilationRepository.count()).isZero();
    }

    @Test
    void update_partialTitleAndPinned_keepsEvents() {
        Event event = saveEvent("First", EventState.PUBLISHED);
        CompilationResponseDto created = compilationService.add(newDto("Подборка", List.of(event.getId()), false));

        CompilationResponseDto updated = compilationService.update(created.getId(),
                UpdateCompilationRequestDto.builder().title("Новое имя").pinned(true).build());

        assertThat(updated.getTitle()).isEqualTo("Новое имя");
        assertThat(updated.isPinned()).isTrue();
        assertThat(updated.getEvents()).extracting(EventShortResponseDto::getId)
                .containsExactly(event.getId());
    }

    @Test
    void update_events_replacesWholeList() {
        Event first = saveEvent("First", EventState.PUBLISHED);
        Event second = saveEvent("Second", EventState.PUBLISHED);
        CompilationResponseDto created = compilationService.add(newDto("Подборка", List.of(first.getId()), false));

        CompilationResponseDto updated = compilationService.update(created.getId(),
                UpdateCompilationRequestDto.builder().events(List.of(second.getId())).build());

        assertThat(updated.getEvents()).extracting(EventShortResponseDto::getId)
                .containsExactly(second.getId())
                .doesNotContain(first.getId());
    }

    @Test
    void update_unknownCompilation_throwsNotFound() {
        assertThrows(EntityNotFoundException.class,
                () -> compilationService.update(999L, UpdateCompilationRequestDto.builder().pinned(true).build()));
    }

    @Test
    void update_duplicateTitle_throwsAlreadyExists() {
        compilationService.add(newDto("Первая", null, null));
        CompilationResponseDto second = compilationService.add(newDto("Вторая", null, null));

        assertThrows(EntityAlreadyExistsException.class, () -> compilationService.update(second.getId(),
                UpdateCompilationRequestDto.builder().title("Первая").build()));
    }

    @Test
    void update_unknownEvent_throwsNotFound() {
        CompilationResponseDto created = compilationService.add(newDto("Подборка", null, null));

        assertThrows(EntityNotFoundException.class, () -> compilationService.update(created.getId(),
                UpdateCompilationRequestDto.builder().events(List.of(999L)).build()));
    }

    @Test
    void delete_existingCompilation_removesIt() {
        CompilationResponseDto created = compilationService.add(newDto("Подборка", null, null));

        compilationService.delete(created.getId());

        assertThat(compilationRepository.findById(created.getId())).isEmpty();
    }

    @Test
    void delete_unknownCompilation_throwsNotFound() {
        assertThrows(EntityNotFoundException.class, () -> compilationService.delete(999L));
    }

    @Test
    void getById_publicExcludesNotPublishedEvents() {
        Event published = saveEvent("Published", EventState.PUBLISHED);
        Event pending = saveEvent("Pending", EventState.PENDING);
        CompilationResponseDto created = compilationService.add(
                newDto("Подборка", List.of(published.getId(), pending.getId()), false));

        CompilationResponseDto found = compilationService.getById(created.getId());

        assertThat(found.getEvents()).extracting(EventShortResponseDto::getId)
                .containsExactly(published.getId())
                .doesNotContain(pending.getId());
    }

    @Test
    void getById_fillsConfirmedRequestsAndViews() {
        Event published = saveEvent("Published", EventState.PUBLISHED);
        requestRepository.save(Request.builder()
                .event(published)
                .requester(requester)
                .status(RequestStatus.CONFIRMED)
                .build());
        String eventUri = "/events/" + published.getId();
        when(statsClient.getStats(any())).thenReturn(List.of(
                StatsResponseDto.builder().app("ewm-main-service").uri(eventUri).hits(6L).build()));
        CompilationResponseDto created = compilationService.add(
                newDto("Подборка", List.of(published.getId()), false));

        CompilationResponseDto found = compilationService.getById(created.getId());

        assertThat(found.getEvents()).hasSize(1);
        assertThat(found.getEvents().getFirst().getConfirmedRequests()).isEqualTo(1L);
        assertThat(found.getEvents().getFirst().getViews()).isEqualTo(6L);
    }

    @Test
    void getAll_returnsPageOrderedByIdDesc() {
        compilationService.add(newDto("Первая", null, false));
        compilationService.add(newDto("Вторая", null, true));
        compilationService.add(newDto("Третья", null, true));

        assertThat(compilationService.getAll(null, 0, 10))
                .extracting(CompilationResponseDto::getTitle)
                .containsExactly("Третья", "Вторая", "Первая");
        assertThat(compilationService.getAll(null, 1, 1))
                .extracting(CompilationResponseDto::getTitle)
                .containsExactly("Вторая");
    }

    @Test
    void getAll_pinnedFilterSelectsOnlyMatchingCompilations() {
        compilationService.add(newDto("Первая", null, false));
        compilationService.add(newDto("Вторая", null, true));

        assertThat(compilationService.getAll(true, 0, 10))
                .extracting(CompilationResponseDto::getTitle)
                .containsExactly("Вторая");
        assertThat(compilationService.getAll(false, 0, 10))
                .extracting(CompilationResponseDto::getTitle)
                .containsExactly("Первая");
    }

    @Test
    void getAll_statsUnavailable_returnsZeroViews() {
        Event published = saveEvent("Published", EventState.PUBLISHED);
        compilationService.add(newDto("Подборка", List.of(published.getId()), false));
        when(statsClient.getStats(any())).thenThrow(new StatsClientException("stats down", null));

        List<CompilationResponseDto> found = compilationService.getAll(null, 0, 10);

        assertThat(found).hasSize(1);
        assertThat(found.getFirst().getEvents().getFirst().getViews()).isZero();
    }

    private NewCompilationRequestDto newDto(String title, List<Long> events, Boolean pinned) {
        return NewCompilationRequestDto.builder()
                .title(title)
                .events(events)
                .pinned(pinned)
                .build();
    }

    private Event saveEvent(String title, EventState state) {
        return eventRepository.save(Event.builder()
                .title(title)
                .annotation("Достаточно длинная аннотация события")
                .description("Достаточно длинное описание события для теста")
                .category(category)
                .initiator(initiator)
                .eventDate(LocalDateTime.now().plusDays(7))
                .latitude(55.75)
                .longitude(37.62)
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
