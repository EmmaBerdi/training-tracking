package com.training.tracking.repository;

import com.training.tracking.domain.ExerciseImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ExerciseImageRepository extends JpaRepository<ExerciseImage, UUID> {

    /**
     * A picture the user may read: their own, or a library photo. Always scoped like this: an id
     * alone must never be enough to read someone else's picture.
     */
    @Query("SELECT i FROM ExerciseImage i WHERE i.id = :id AND (i.userId = :userId OR i.userId IS NULL)")
    Optional<ExerciseImage> findReadable(@Param("id") UUID id, @Param("userId") Long userId);

    @Query("SELECT i.id FROM ExerciseImage i WHERE i.userId IS NULL AND i.id IN :ids")
    List<UUID> findLibraryIds(@Param("ids") Collection<UUID> ids);

    long countByUserId(Long userId);

    @Query("SELECT COALESCE(SUM(i.byteSize), 0L) FROM ExerciseImage i WHERE i.userId = :userId")
    long sumByteSizeByUserId(@Param("userId") Long userId);

    @Query("SELECT i.id FROM ExerciseImage i WHERE i.userId = :userId AND i.id IN :ids")
    List<UUID> findOwnedIds(@Param("userId") Long userId, @Param("ids") Collection<UUID> ids);

    /**
     * Drops this user's pictures that neither a plan exercise nor a library entry points at any
     * more — nothing can ever reach them again.
     *
     * <p>{@code cutoff} spares images uploaded moments ago: the upload answers before the plan that
     * will reference it is saved, and a save arriving in between would otherwise collect a picture
     * the user is in the middle of attaching.
     */
    @Modifying
    @Query("DELETE FROM ExerciseImage i WHERE i.userId = :userId AND i.createdAt < :cutoff "
            + "AND NOT EXISTS (SELECT 1 FROM Exercise e JOIN e.imageIds img WHERE img = i.id) "
            + "AND NOT EXISTS (SELECT 1 FROM LibraryExercise l JOIN l.imageIds limg WHERE limg = i.id)")
    int deleteUnreferenced(@Param("userId") Long userId, @Param("cutoff") Instant cutoff);

    /**
     * Drops library photos no built-in entry shows any more. {@code cutoff} spares a fresh upload,
     * which answers before the admin assigns it to an entry.
     */
    @Modifying
    @Query("DELETE FROM ExerciseImage i WHERE i.userId IS NULL AND i.createdAt < :cutoff "
            + "AND NOT EXISTS (SELECT 1 FROM LibraryExercise l JOIN l.imageIds limg WHERE limg = i.id)")
    int deleteUnreferencedLibraryPhotos(@Param("cutoff") Instant cutoff);
}
