package ru.practicum.ewm.comment;

import ru.practicum.ewm.comment.dto.CommentRequestDto;
import ru.practicum.ewm.comment.dto.CommentResponseDto;

import java.util.List;

public interface CommentService {
    CommentResponseDto add(Long eventId, Long userId, CommentRequestDto requestDto);

    CommentResponseDto update(Long commentId, Long userId, CommentRequestDto requestDto);

    void delete(Long commentId, Long userId);

    void deleteByAdmin(Long commentId);

    // публичный список
    List<CommentResponseDto> getAllByEventWithPagination(Long eventId, int from, int size);

    // список комментариев пользователя
    List<CommentResponseDto> getAllByAuthorWithPagination(Long userId, int from, int size);
}
