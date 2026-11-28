package ru.practicum.ewm.request;

import ru.practicum.ewm.request.dto.ParticipationRequestResponseDto;

import java.util.List;

public interface RequestService {
    ParticipationRequestResponseDto create(Long userId, Long eventId);

    ParticipationRequestResponseDto cancel(Long userId, Long requestId);

    List<ParticipationRequestResponseDto> getAll(Long userId);
}
