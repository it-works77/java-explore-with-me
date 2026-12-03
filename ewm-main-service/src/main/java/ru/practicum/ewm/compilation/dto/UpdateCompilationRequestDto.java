package ru.practicum.ewm.compilation.dto;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateCompilationRequestDto {
    private List<@Positive Long> events;

    private Boolean pinned;

    @Size(min = 1, max = 50)
    private String title;
}
