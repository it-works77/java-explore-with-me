package ru.practicum.ewm.request.mapper;

import ru.practicum.ewm.request.dto.ParticipationRequestResponseDto;
import ru.practicum.ewm.request.model.Request;

public class RequestMapper {
    public static ParticipationRequestResponseDto mapRequestToParticipationRequestResponseDto(Request request) {
        return ParticipationRequestResponseDto.builder()
                .id(request.getId())
                .requester(request.getRequester().getId())
                .event(request.getEvent().getId())
                .status(request.getStatus())
                .created(request.getCreated())
                .build();
    }
}
