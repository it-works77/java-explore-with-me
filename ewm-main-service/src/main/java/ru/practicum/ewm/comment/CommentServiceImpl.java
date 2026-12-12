package ru.practicum.ewm.comment;

import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ru.practicum.ewm.comment.dto.CommentRequestDto;
import ru.practicum.ewm.comment.dto.CommentResponseDto;
import ru.practicum.ewm.comment.mapper.CommentMapper;
import ru.practicum.ewm.comment.model.Comment;
import ru.practicum.ewm.comment.repository.CommentRepository;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.common.exception.EntityUpdateForbiddenException;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.model.EventState;
import ru.practicum.ewm.event.repository.EventRepository;
import ru.practicum.ewm.user.model.User;
import ru.practicum.ewm.user.repository.UserRepository;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CommentServiceImpl implements CommentService {
    private final CommentRepository commentRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional
    public CommentResponseDto add(Long eventId, Long userId, CommentRequestDto requestDto) {
        log.info("Adding comment for event {} by user {}", eventId, userId);

        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new EntityNotFoundException("Событие не найдено по id=%s".formatted(eventId)));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("Пользователь не найден по id=%s".formatted(userId)));

        if (event.getState() != EventState.PUBLISHED) {
            throw new EntityNotFoundException("Событие не найдено по id=%s".formatted(eventId));
        }
        if (event.getInitiator().getId().equals(userId)) {
            throw new EntityUpdateForbiddenException("Автор не может комментировать своё событие");
        }

        Comment comment = Comment.builder()
                .text(requestDto.getText())
                .author(user)
                .event(event)
                .build();
        commentRepository.save(comment);

        log.debug("Comment added: {}", comment);
        return CommentMapper.mapCommentToCommentResponseDto(comment);
    }

    @Override
    @Transactional
    public CommentResponseDto update(Long commentId, Long userId, CommentRequestDto requestDto) {
        log.info("Updating comment {} by user {}", commentId, userId);
        Comment comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new EntityNotFoundException("Комментарий не найден по id=%s".formatted(commentId)));
        if (!comment.getAuthor().getId().equals(userId)) {
            throw new EntityUpdateForbiddenException("Пользователь не может изменять чужие комментарии");
        }
        comment.setText(requestDto.getText());
        Comment saved = commentRepository.saveAndFlush(comment);
        log.debug("Comment updated: {}", saved);
        return CommentMapper.mapCommentToCommentResponseDto(saved);
    }

    @Override
    @Transactional
    public void delete(Long commentId, Long userId) {
        log.info("Deleting comment {} by user {}", commentId, userId);

        Comment comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new EntityNotFoundException("Комментарий не найден по id=%s".formatted(commentId)));
        if (!comment.getAuthor().getId().equals(userId)) {
            throw new EntityUpdateForbiddenException("Пользователь не может удалять чужие комментарии");
        }
        commentRepository.delete(comment);
        log.debug("Comment deleted: {}", comment);
    }

    @Override
    @Transactional
    public void deleteByAdmin(Long commentId) {
        log.info("Deleting comment {} by admin", commentId);
        Comment comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new EntityNotFoundException("Комментарий не найден по id=%s".formatted(commentId)));
        commentRepository.delete(comment);
        log.debug("Comment deleted by admin: {}", commentId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CommentResponseDto> getAllByEventWithPagination(Long eventId, int from, int size) {
        log.info("Getting comments by event {}", eventId);
        eventRepository.findByIdAndState(eventId, EventState.PUBLISHED)
                .orElseThrow(() -> new EntityNotFoundException("Событие не найдено по id=%s".formatted(eventId)));

        return commentRepository.findAllByEventId(eventId, from, size).stream()
                .map(CommentMapper::mapCommentToCommentResponseDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CommentResponseDto> getAllByAuthorWithPagination(Long userId, int from, int size) {
        log.info("Getting comments by author {}", userId);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("Пользователь не найден по id=%s".formatted(userId)));

        return commentRepository.findAllByUserId(userId, from, size).stream()
                .map(CommentMapper::mapCommentToCommentResponseDto)
                .toList();
    }
}
