package ru.practicum.ewm.request.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventRequestStatusUpdateResultDto {
    private List<ParticipationRequestResponseDto> confirmedRequests;

    private List<ParticipationRequestResponseDto> rejectedRequests;
}
