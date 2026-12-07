package ru.practicum.ewm.comment.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.practicum.ewm.comment.model.Comment;

import java.util.List;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    @Query(value = "SELECT * FROM comments " +
            "WHERE event_id = :eventId " +
            "ORDER BY created DESC, id DESC " +
            "LIMIT :size OFFSET :from", nativeQuery = true)
    List<Comment> findAllByEventId(@Param("eventId") Long eventId,
                                   @Param("from") int from,
                                   @Param("size") int size);

    @Query(value = "SELECT * FROM comments " +
            "WHERE author_id = :userId " +
            "ORDER BY created DESC, id DESC " +
            "LIMIT :size OFFSET :from", nativeQuery = true)
    List<Comment> findAllByUserId(@Param("userId") Long userId,
                                   @Param("from") int from,
                                   @Param("size") int size);
}
