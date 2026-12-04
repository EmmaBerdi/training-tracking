package com.training.tracking.repository;

import com.training.tracking.domain.PlannedSession;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlannedSessionRepository extends JpaRepository<PlannedSession, Long> {

    /** The rule comes along because the DTO reports whether the series rotates its plans. */
    @EntityGraph(attributePaths = "rule")
    List<PlannedSession> findAllByUserIdAndScheduledDateBetweenOrderByScheduledDateAscScheduledTimeAsc(
            Long userId, LocalDate from, LocalDate to);

    Optional<PlannedSession> findByExternalIdAndUserId(UUID externalId, Long userId);

    long countBySessionTypeId(Long sessionTypeId);

    /** Occurrences a rule has already materialized in this window, keyed by their original date. */
    List<PlannedSession> findAllByRule_IdAndOccurrenceDateBetween(Long ruleId, LocalDate from, LocalDate to);

    List<PlannedSession> findAllByRule_IdAndOccurrenceDateGreaterThanEqual(Long ruleId, LocalDate from);
}
