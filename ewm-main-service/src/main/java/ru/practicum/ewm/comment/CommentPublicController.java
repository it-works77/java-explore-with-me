package ru.practicum.ewm.comment;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import ru.practicum.ewm.comment.dto.CommentResponseDto;

import java.util.List;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/events")
public class CommentPublicController {
    private final CommentService commentService;

    @GetMapping("/{eventId}/comments")
    public List<CommentResponseDto> getComments(@PathVariable @Positive Long eventId,
                                                @RequestParam(defaultValue = "0") @PositiveOrZero int from,
                                                @RequestParam(defaultValue = "10") @Positive int size) {
        return commentService.getAllByEventWithPagination(eventId, from, size);
    }
}
