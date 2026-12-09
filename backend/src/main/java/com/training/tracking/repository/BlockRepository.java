package com.training.tracking.repository;

import com.training.tracking.domain.Block;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BlockRepository extends JpaRepository<Block, Long> {
    List<Block> findAllByUserIdOrderByPosition(Long userId);

    long countByBlockKindId(Long blockKindId);

    /**
     * Clears the supersets and circuits before the blocks, which a batch delete would leave behind;
     * see {@link ExerciseRepository#deleteStepsByUserId}. Their members must be gone first.
     */
    @Modifying
    @Query(value = "DELETE FROM exercise_group WHERE block_id IN (SELECT id FROM block WHERE user_id = :userId)",
            nativeQuery = true)
    void deleteGroupsByUserId(@Param("userId") Long userId);
}
