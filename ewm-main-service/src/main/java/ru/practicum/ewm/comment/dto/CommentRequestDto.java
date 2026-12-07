package ru.practicum.ewm.comment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.NoArgsConstructor;
import lombok.Data;

@Data
@NoArgsConstructor
public class CommentRequestDto {
    @NotBlank
    @Size(min = 1, max = 1000)
    private String text;
}
