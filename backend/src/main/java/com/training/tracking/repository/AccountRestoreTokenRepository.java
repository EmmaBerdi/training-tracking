package com.training.tracking.repository;

import com.training.tracking.domain.AccountRestoreToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AccountRestoreTokenRepository extends JpaRepository<AccountRestoreToken, Long> {
    Optional<AccountRestoreToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("DELETE FROM AccountRestoreToken t WHERE t.userId = :userId")
    void deleteAllByUserId(@Param("userId") Long userId);
}
