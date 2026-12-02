package com.training.tracking.repository;

import com.training.tracking.domain.CalendarFeed;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CalendarFeedRepository extends JpaRepository<CalendarFeed, Long> {
    Optional<CalendarFeed> findByTokenHash(String tokenHash);

    Optional<CalendarFeed> findByUserId(Long userId);

    /** Runs at once, so a new feed for the same account can be inserted in the same transaction. */
    @Modifying
    @Query("DELETE FROM CalendarFeed f WHERE f.userId = :userId")
    void deleteAllByUserId(@Param("userId") Long userId);
}
