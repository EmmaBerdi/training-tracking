package com.training.tracking.repository;

import com.training.tracking.domain.BlockKind;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BlockKindRepository extends JpaRepository<BlockKind, Long> {

    /** The defaults and this user's own, defaults first. */
    List<BlockKind> findAllByUserIdIsNullOrUserIdOrderByIdAsc(Long userId);

    Optional<BlockKind> findByExternalId(UUID externalId);

    long countByUserId(Long userId);
}
