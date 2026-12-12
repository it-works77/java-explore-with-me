package ru.practicum.ewm.comment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import ru.practicum.ewm.comment.dto.CommentRequestDto;
import ru.practicum.ewm.comment.dto.CommentResponseDto;

import java.util.List;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/users")
public class CommentController {
    private final CommentService commentService;

    @PostMapping("/{userId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponseDto addComment(@PathVariable @Positive Long userId,
                                         @RequestParam @Positive Long eventId,
                                         @RequestBody @Valid CommentRequestDto requestDto) {
        return commentService.add(eventId, userId, requestDto);
    }

    @PatchMapping("/{userId}/comments/{commentId}")
    public CommentResponseDto updateComment(@PathVariable @Positive Long userId,
                                             @PathVariable @Positive Long commentId,
                                             @RequestBody @Valid CommentRequestDto requestDto) {
        return commentService.update(commentId, userId, requestDto);
    }

    @DeleteMapping("/{userId}/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteComment(@PathVariable @Positive Long userId,
                               @PathVariable @Positive Long commentId) {
        commentService.delete(commentId, userId);
    }

    @GetMapping("/{userId}/comments")
    public List<CommentResponseDto> getComments(@PathVariable @Positive Long userId,
                                                @RequestParam(defaultValue = "0") @PositiveOrZero int from,
                                                @RequestParam(defaultValue = "10") @Positive int size) {
        return commentService.getAllByAuthorWithPagination(userId, from, size);
    }
}
