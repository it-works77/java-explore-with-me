package ru.practicum.ewm.compilation.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.practicum.ewm.compilation.model.Compilation;

import java.util.List;

public interface CompilationRepository extends JpaRepository<Compilation, Long> {

    boolean existsByTitle(String title);

    @Query(value = "SELECT c.* FROM compilations c " +
            "ORDER BY c.id DESC LIMIT :size OFFSET :offset", nativeQuery = true)
    List<Compilation> findAllWithPagination(@Param("offset") int offset,
                                            @Param("size") int size);

    @Query(value = "SELECT c.* FROM compilations c " +
            "WHERE c.pinned = :pinned " +
            "ORDER BY c.id DESC LIMIT :size OFFSET :offset", nativeQuery = true)
    List<Compilation> findAllByPinnedWithPagination(@Param("pinned") boolean pinned,
                                                    @Param("offset") int offset,
                                                    @Param("size") int size);

    @Query("SELECT DISTINCT c " +
            "FROM Compilation c " +
            "LEFT JOIN FETCH c.events e " +
            "LEFT JOIN FETCH e.category " +
            "LEFT JOIN FETCH e.initiator " +
            "WHERE c.id IN :compilationIds")
    List<Compilation> findAllByIdWithEvents(@Param("compilationIds") List<Long> compilationIds);
}
