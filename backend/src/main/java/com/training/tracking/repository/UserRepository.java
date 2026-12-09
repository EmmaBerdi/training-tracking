package com.training.tracking.repository;

import com.training.tracking.domain.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Email lookups take an already lower-cased address and compare it with lower(email), so accounts
 * registered with capitals before addresses were normalised are still found. lower(), not the
 * upper() that Spring's IgnoreCase generates, so Postgres can use uq_user_email_lower.
 */
public interface UserRepository extends JpaRepository<User, Long> {
    @Query("select u from User u where lower(u.email) = :email")
    Optional<User> findByNormalizedEmail(String email);

    Optional<User> findByExternalId(UUID externalId);

    @Query("select count(u) > 0 from User u where lower(u.email) = :email")
    boolean existsByNormalizedEmail(String email);

    @Query("select count(u) from User u where u.admin = true and u.status = :status and u.id <> :id")
    long countAdminsByStatusExcept(String status, Long id);

    List<User> findAllByStatusAndDeletionDueAtLessThanEqual(String status, Instant now);

    /** Holds the row until the transaction ends, so one user's saves run one after another. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(Long id);
}
