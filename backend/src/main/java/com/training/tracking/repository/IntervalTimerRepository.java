package com.training.tracking.repository;

import com.training.tracking.domain.IntervalTimer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IntervalTimerRepository extends JpaRepository<IntervalTimer, Long> {
    List<IntervalTimer> findAllByUserIdOrderById(Long userId);

    Optional<IntervalTimer> findByExternalIdAndUserId(UUID externalId, Long userId);

    @Query("SELECT t FROM IntervalTimer t WHERE t.userId = :userId AND t.externalId IN :externalIds")
    List<IntervalTimer> findOwned(@Param("userId") Long userId,
                                  @Param("externalIds") Collection<UUID> externalIds);
}
