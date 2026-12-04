package com.training.tracking.repository;

import com.training.tracking.domain.LibraryExercise;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LibraryExerciseRepository extends JpaRepository<LibraryExercise, Long> {

    /**
     * The entries a user may see whose name contains {@code pattern}: built-in ones, their own, and
     * those others have shared. Names starting with {@code prefix} come first. Both patterns are
     * lower-case LIKE patterns with {@code \} as the escape character.
     */
    @Query("""
            SELECT e FROM LibraryExercise e
            WHERE (e.userId IS NULL OR e.userId = :userId OR e.visibility = :shared)
              AND LOWER(e.name) LIKE :pattern ESCAPE '\\'
              AND (:type IS NULL OR e.type = :type)
              AND (:blockKind IS NULL OR e.blockKind = :blockKind)
            ORDER BY CASE WHEN LOWER(e.name) LIKE :prefix ESCAPE '\\' THEN 0 ELSE 1 END, LOWER(e.name)
            """)
    List<LibraryExercise> search(@Param("userId") Long userId,
                                 @Param("shared") String shared,
                                 @Param("pattern") String pattern,
                                 @Param("prefix") String prefix,
                                 @Param("type") String type,
                                 @Param("blockKind") String blockKind,
                                 Pageable page);

    List<LibraryExercise> findAllBySource(String source);

    Optional<LibraryExercise> findByExternalId(UUID externalId);

    Optional<LibraryExercise> findByExternalIdAndUserId(UUID externalId, Long userId);

    long countByUserId(Long userId);

    /** Whether the user already has another entry by this name, ignoring case; {@code exceptId} may be null. */
    @Query("""
            SELECT COUNT(e) > 0 FROM LibraryExercise e
            WHERE e.userId = :userId AND LOWER(e.name) = LOWER(:name) AND (:exceptId IS NULL OR e.id <> :exceptId)
            """)
    boolean nameTaken(@Param("userId") Long userId, @Param("name") String name, @Param("exceptId") Long exceptId);

    /**
     * Whether everyone already sees an entry by this name, ignoring case: a built-in one, or one
     * another user shares. The caller's own entries are {@link #nameTaken}'s business.
     */
    @Query("""
            SELECT COUNT(e) > 0 FROM LibraryExercise e
            WHERE LOWER(e.name) = LOWER(:name)
              AND (e.userId IS NULL OR (e.userId <> :userId AND e.visibility = :shared))
            """)
    boolean nameInLibrary(@Param("userId") Long userId, @Param("name") String name, @Param("shared") String shared);
}
