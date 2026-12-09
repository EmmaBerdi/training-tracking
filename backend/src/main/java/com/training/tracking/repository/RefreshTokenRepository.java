package com.training.tracking.repository;

import com.training.tracking.domain.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Claims a live token for rotation in one statement, so of two refreshes racing with the same
     * token only one gets 1 back: the database re-checks the condition once the first has committed.
     */
    @Modifying
    @Query("UPDATE RefreshToken t SET t.revoked = true, t.rotatedAt = :now "
            + "WHERE t.tokenHash = :tokenHash AND t.revoked = false AND t.expiresAt > :now")
    int rotate(@Param("tokenHash") String tokenHash, @Param("now") Instant now);

    @Modifying
    @Query("UPDATE RefreshToken t SET t.revoked = true WHERE t.familyId = :familyId AND t.revoked = false")
    void revokeFamily(@Param("familyId") UUID familyId);

    /**
     * The account's sessions: rotation keeps exactly one live token per family, so each row is one
     * signed-in device.
     */
    @Query("SELECT t FROM RefreshToken t WHERE t.user.id = :userId AND t.revoked = false AND t.expiresAt > :now "
            + "ORDER BY t.createdAt DESC, t.id DESC")
    List<RefreshToken> findLiveByUserId(@Param("userId") Long userId, @Param("now") Instant now);

    /** Scoped to the account, so nobody can end another account's session by guessing its id. */
    @Modifying
    @Query("UPDATE RefreshToken t SET t.revoked = true "
            + "WHERE t.familyId = :familyId AND t.user.id = :userId AND t.revoked = false")
    int revokeFamilyOfUser(@Param("familyId") UUID familyId, @Param("userId") Long userId);

    @Modifying
    @Query("UPDATE RefreshToken t SET t.revoked = true WHERE t.user.id = :userId AND t.revoked = false")
    void revokeAllForUser(@Param("userId") Long userId);

    @Modifying
    @Query("DELETE FROM RefreshToken t WHERE t.expiresAt < :cutoff")
    int deleteAllExpiredBefore(@Param("cutoff") Instant cutoff);
}
