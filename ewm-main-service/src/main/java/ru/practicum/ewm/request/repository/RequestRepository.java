package ru.practicum.ewm.request.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.practicum.ewm.request.model.Request;
import ru.practicum.ewm.request.model.RequestStatus;

import java.util.List;
import java.util.Optional;

public interface RequestRepository extends JpaRepository<Request, Long> {

    Optional<Request> findByIdAndRequesterId(Long id, Long requesterId);

    boolean existsByEventIdAndRequesterIdAndStatusNot(Long eventId, Long requesterId, RequestStatus status);

    long countByEventIdAndStatus(Long eventId, RequestStatus requestStatus);

    List<Request> findAllByRequesterId(Long requesterId);
}
