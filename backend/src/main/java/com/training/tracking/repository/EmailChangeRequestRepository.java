package com.training.tracking.repository;

import com.training.tracking.domain.EmailChangeRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface EmailChangeRequestRepository extends JpaRepository<EmailChangeRequest, Long> {
    Optional<EmailChangeRequest> findFirstByUserIdOrderByCreatedAtDescIdDesc(Long userId);
    long countByUserIdAndCreatedAtAfter(Long userId, Instant since);

    @Modifying
    @Query("DELETE FROM EmailChangeRequest r WHERE r.createdAt < :cutoff")
    int deleteAllCreatedBefore(@Param("cutoff") Instant cutoff);
}
