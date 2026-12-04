package com.training.tracking.repository;

import com.training.tracking.domain.SessionType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SessionTypeRepository extends JpaRepository<SessionType, Long> {
    List<SessionType> findAllByUserIdIsNullOrUserId(Long userId);

    Optional<SessionType> findByExternalId(UUID externalId);

    boolean existsByUserIdAndLabelIgnoreCase(Long userId, String label);
}
