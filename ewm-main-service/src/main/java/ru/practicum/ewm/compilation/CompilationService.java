package ru.practicum.ewm.compilation;

import ru.practicum.ewm.compilation.dto.CompilationResponseDto;
import ru.practicum.ewm.compilation.dto.NewCompilationRequestDto;
import ru.practicum.ewm.compilation.dto.UpdateCompilationRequestDto;

import java.util.List;

public interface CompilationService {
    CompilationResponseDto add(NewCompilationRequestDto dto);

    CompilationResponseDto update(Long compId, UpdateCompilationRequestDto dto);

    void delete(Long compId);

    CompilationResponseDto getById(Long compId);

    List<CompilationResponseDto> getAll(Boolean pinned, int from, int size);
}
