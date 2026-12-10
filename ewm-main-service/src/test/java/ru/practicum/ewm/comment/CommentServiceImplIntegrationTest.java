package ru.practicum.ewm.comment;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import ru.practicum.ewm.category.model.Category;
import ru.practicum.ewm.category.repository.CategoryRepository;
import ru.practicum.ewm.comment.dto.CommentRequestDto;
import ru.practicum.ewm.comment.dto.CommentResponseDto;
import ru.practicum.ewm.comment.model.Comment;
import ru.practicum.ewm.comment.repository.CommentRepository;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.common.exception.EntityUpdateForbiddenException;
import ru.practicum.ewm.compilation.repository.CompilationRepository;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.model.EventState;
import ru.practicum.ewm.event.repository.EventRepository;
import ru.practicum.ewm.request.repository.RequestRepository;
import ru.practicum.ewm.user.model.User;
import ru.practicum.ewm.user.repository.UserRepository;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class CommentServiceImplIntegrationTest {

    @Autowired
    private CommentService commentService;

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private RequestRepository requestRepository;

    @Autowired
    private CompilationRepository compilationRepository;

    private User initiator;
    private User author;
    private User another;
    private Category category;
    private Event publishedEvent;

    @BeforeEach
    void setUp() {
        clearDatabase();
        initiator = saveUser("Initiator", "initiator@mail.ru");
        author = saveUser("Author", "author@mail.ru");
        another = saveUser("Another", "another@mail.ru");
        category = categoryRepository.save(Category.builder().name("Concert").build());
        publishedEvent = saveEvent(EventState.PUBLISHED);
    }

    @AfterEach
    void tearDown() {
        clearDatabase();
    }

    @Test
    void add_publishedEventByAnotherUser_createsComment() {
        CommentResponseDto result = commentService.add(publishedEvent.getId(), author.getId(), request("Текст"));

        assertThat(result.getId()).isNotNull();
        assertThat(result.getText()).isEqualTo("Текст");
        assertThat(result.getAuthorId()).isEqualTo(author.getId());
        assertThat(result.getEventId()).isEqualTo(publishedEvent.getId());
        assertThat(result.getCreated()).isNotNull();
        assertThat(commentRepository.findById(result.getId())).isPresent();
    }

    @Test
    void add_ownEvent_throwsForbidden() {
        assertThrows(EntityUpdateForbiddenException.class,
                () -> commentService.add(publishedEvent.getId(), initiator.getId(), request("Текст")));
        assertThat(commentRepository.count()).isZero();
    }

    @Test
    void add_pendingEvent_throwsNotFound() {
        Event pending = saveEvent(EventState.PENDING);

        assertThrows(EntityNotFoundException.class,
                () -> commentService.add(pending.getId(), author.getId(), request("Текст")));
        assertThat(commentRepository.count()).isZero();
    }

    @Test
    void add_canceledEvent_throwsNotFound() {
        Event canceled = saveEvent(EventState.CANCELED);

        assertThrows(EntityNotFoundException.class,
                () -> commentService.add(canceled.getId(), author.getId(), request("Текст")));
        assertThat(commentRepository.count()).isZero();
    }

    @Test
    void add_unknownEvent_throwsNotFound() {
        assertThrows(EntityNotFoundException.class,
                () -> commentService.add(999L, author.getId(), request("Текст")));
    }

    @Test
    void add_unknownUser_throwsNotFound() {
        assertThrows(EntityNotFoundException.class,
                () -> commentService.add(publishedEvent.getId(), 999L, request("Текст")));
    }

    @Test
    void update_ownComment_changesText() {
        CommentResponseDto created = commentService.add(publishedEvent.getId(), author.getId(), request("Старый текст"));

        CommentResponseDto updated = commentService.update(created.getId(), author.getId(), request("Новый текст"));

        assertThat(updated.getId()).isEqualTo(created.getId());
        assertThat(updated.getText()).isEqualTo("Новый текст");
        assertThat(commentRepository.findById(created.getId()).orElseThrow().getUpdated()).isNotNull();
    }

    @Test
    void update_ownComment_returnsUpdatedFieldFromDatabase() {
        CommentResponseDto created = commentService.add(publishedEvent.getId(), author.getId(), request("Старый текст"));
        LocalDateTime updatedAtCreation = created.getUpdated();

        CommentResponseDto updated = commentService.update(created.getId(), author.getId(), request("Новый текст"));

        Comment saved = commentRepository.findById(created.getId()).orElseThrow();
        assertThat(updated.getUpdated())
                .as("PATCH должен вернуть updated, проставленный при flush, а не до него")
                .isNotNull()
                .isEqualTo(saved.getUpdated())
                .isAfter(updatedAtCreation);
    }

    @Test
    void update_foreignComment_throwsForbidden() {
        CommentResponseDto created = commentService.add(publishedEvent.getId(), author.getId(), request("Текст"));

        assertThrows(EntityUpdateForbiddenException.class,
                () -> commentService.update(created.getId(), another.getId(), request("Чужой текст")));
    }

    @Test
    void update_unknownComment_throwsNotFound() {
        assertThrows(EntityNotFoundException.class,
                () -> commentService.update(999L, author.getId(), request("Текст")));
    }

    @Test
    void delete_ownComment_removesIt() {
        CommentResponseDto created = commentService.add(publishedEvent.getId(), author.getId(), request("Текст"));

        commentService.delete(created.getId(), author.getId());

        assertThat(commentRepository.findById(created.getId())).isEmpty();
    }

    @Test
    void delete_foreignComment_throwsForbidden() {
        CommentResponseDto created = commentService.add(publishedEvent.getId(), author.getId(), request("Текст"));

        assertThrows(EntityUpdateForbiddenException.class,
                () -> commentService.delete(created.getId(), another.getId()));
        assertThat(commentRepository.findById(created.getId())).isPresent();
    }

    @Test
    void delete_unknownComment_throwsNotFound() {
        assertThrows(EntityNotFoundException.class, () -> commentService.delete(999L, author.getId()));
    }

    @Test
    void deleteByAdmin_anyComment_removesIt() {
        CommentResponseDto created = commentService.add(publishedEvent.getId(), author.getId(), request("Текст"));

        commentService.deleteByAdmin(created.getId());

        assertThat(commentRepository.findById(created.getId())).isEmpty();
    }

    @Test
    void deleteByAdmin_unknownComment_throwsNotFound() {
        assertThrows(EntityNotFoundException.class, () -> commentService.deleteByAdmin(999L));
    }

    @Test
    void getAllByEvent_published_returnsCommentsWithPagination() {
        commentService.add(publishedEvent.getId(), author.getId(), request("Первый"));
        commentService.add(publishedEvent.getId(), another.getId(), request("Второй"));
        commentService.add(publishedEvent.getId(), author.getId(), request("Третий"));

        List<CommentResponseDto> all = commentService.getAllByEventWithPagination(publishedEvent.getId(), 0, 10);
        List<CommentResponseDto> page = commentService.getAllByEventWithPagination(publishedEvent.getId(), 1, 1);

        assertThat(all).hasSize(3);
        assertThat(all).extracting(CommentResponseDto::getEventId).containsOnly(publishedEvent.getId());
        assertThat(all.getFirst().getCreated()).isAfterOrEqualTo(all.getLast().getCreated());
        assertThat(page).hasSize(1);
    }

    @Test
    void getAllByEvent_pendingOrCanceled_throwsNotFound() {
        Event pending = saveEvent(EventState.PENDING);
        Event canceled = saveEvent(EventState.CANCELED);

        assertThrows(EntityNotFoundException.class,
                () -> commentService.getAllByEventWithPagination(pending.getId(), 0, 10));
        assertThrows(EntityNotFoundException.class,
                () -> commentService.getAllByEventWithPagination(canceled.getId(), 0, 10));
    }

    @Test
    void getAllByAuthor_returnsOnlyOwnComments() {
        commentService.add(publishedEvent.getId(), author.getId(), request("Мой"));
        commentService.add(publishedEvent.getId(), another.getId(), request("Чужой"));

        List<CommentResponseDto> result = commentService.getAllByAuthorWithPagination(author.getId(), 0, 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().getText()).isEqualTo("Мой");
        assertThat(result.getFirst().getAuthorId()).isEqualTo(author.getId());
    }

    @Test
    void getAllByAuthor_unknownUser_throwsNotFound() {
        assertThrows(EntityNotFoundException.class,
                () -> commentService.getAllByAuthorWithPagination(999L, 0, 10));
    }

    @Test
    void deleteEvent_cascadesComments() {
        CommentResponseDto created = commentService.add(publishedEvent.getId(), author.getId(), request("Текст"));
        assertThat(commentRepository.findById(created.getId())).isPresent();

        eventRepository.delete(publishedEvent);

        assertThat(commentRepository.findById(created.getId())).isEmpty();
    }

    private User saveUser(String name, String email) {
        return userRepository.save(User.builder().name(name).email(email).build());
    }

    private Event saveEvent(EventState state) {
        return eventRepository.save(Event.builder()
                .title("Concert")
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

    private CommentRequestDto request(String text) {
        CommentRequestDto dto = new CommentRequestDto();
        dto.setText(text);
        return dto;
    }

    private void clearDatabase() {
        commentRepository.deleteAll();
        compilationRepository.deleteAll();
        requestRepository.deleteAll();
        eventRepository.deleteAll();
        categoryRepository.deleteAll();
        userRepository.deleteAll();
    }
}
