package ru.practicum.ewm.request.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.practicum.ewm.request.model.Request;
import ru.practicum.ewm.request.model.RequestStatus;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RequestRepository extends JpaRepository<Request, Long> {

    Optional<Request> findByIdAndRequesterId(Long id, Long requesterId);

    boolean existsByEventIdAndRequesterId(Long eventId, Long requesterId);

    long countByEventIdAndStatus(Long eventId, RequestStatus requestStatus);

    List<Request> findAllByRequesterId(Long requesterId);

    List<Request> findAllByEventId(Long eventId);

    List<Request> findAllByEventIdAndStatus(Long eventId, RequestStatus status);

    List<Request> findByIdInAndEventId(Collection<Long> ids, Long eventId);

    @Query("SELECT r.event.id AS eventId, COUNT(r) AS count " +
            "FROM Request r " +
            "WHERE r.event.id IN :eventIds AND r.status = :status " +
            "GROUP BY r.event.id")
    List<RequestCountProjection> countByEventIdsAndStatus(@Param("eventIds") Collection<Long> eventIds,
                                                          @Param("status") RequestStatus status);

    @Query("SELECT r.event.id FROM Request r " +
            "WHERE r.id = :id AND r.requester.id = :requesterId")
    Optional<Long> findEventIdByIdAndRequesterId(@Param("id") Long requestId,
                                                @Param("requesterId") Long userId);
}
