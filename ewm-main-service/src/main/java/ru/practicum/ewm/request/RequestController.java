package ru.practicum.ewm.request;

import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.practicum.ewm.request.dto.ParticipationRequestResponseDto;

import java.util.List;

@RestController
@Validated
@RequestMapping("/users")
@RequiredArgsConstructor
public class RequestController {
    private final RequestService requestService;

    @PostMapping("/{userId}/requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ParticipationRequestResponseDto createRequest(@PathVariable @Positive Long userId,
                                                         @RequestParam("eventId") @Positive Long eventId) {
        return requestService.create(userId, eventId);
    }

    @PatchMapping("/{userId}/requests/{requestId}/cancel")
    public ParticipationRequestResponseDto cancelRequest(@PathVariable @Positive Long userId,
                                                         @PathVariable @Positive Long requestId) {
        return requestService.cancel(userId, requestId);
    }

    @GetMapping("/{userId}/requests")
    public List<ParticipationRequestResponseDto> getRequests(@PathVariable @Positive Long userId) {
        return requestService.getAll(userId);
    }
}
