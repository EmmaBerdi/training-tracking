package com.training.tracking.service;

import com.training.tracking.domain.User;
import com.training.tracking.repository.InvitationRepository;
import com.training.tracking.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Removes an account with all its data, without looking at any of it: for an admin deleting an
 * account, and for the cleanup ending a deletion's grace period. Or only what it trained with, for
 * a user starting over.
 */
@Service
public class AccountDataService {

    private final UserRepository userRepository;
    private final InvitationRepository invitationRepository;
    private final StateService stateService;
    private final EntityManager entityManager;

    public AccountDataService(UserRepository userRepository,
                              InvitationRepository invitationRepository,
                              StateService stateService,
                              EntityManager entityManager) {
        this.userRepository = userRepository;
        this.invitationRepository = invitationRepository;
        this.stateService = stateService;
        this.entityManager = entityManager;
    }

    @Transactional
    public void deleteAccount(User user) {
        deleteTrainingData(user.getId());
        deleteSignInData(user.getId());
        userRepository.delete(user);
    }

    /**
     * Plans, logs, calendar, timers, the user's own activities, block kinds and library entries, and
     * every photo. The account itself, its sessions and its calendar feed link stay.
     *
     * <p>Children before parents, explicit rather than left to ON DELETE CASCADE, like StateService's
     * wipe: in Postgres a cascade from "user" can reach session_type before the rows that RESTRICT
     * it. A new table holding a user's rows has to be added here or to {@link #deleteSignInData},
     * or deleting an account that has some fails on the foreign key.
     */
    @Transactional
    public void deleteTrainingData(Long userId) {
        bulkDelete("DELETE FROM PlannedSession p WHERE p.userId = :userId", userId);
        bulkDelete("DELETE FROM RecurringRuleException e WHERE e.id.ruleId IN "
                + "(SELECT r.id FROM RecurringRule r WHERE r.userId = :userId)", userId);
        bulkDelete("DELETE FROM RecurringRulePlan p WHERE p.id.ruleId IN "
                + "(SELECT r.id FROM RecurringRule r WHERE r.userId = :userId)", userId);
        bulkDelete("DELETE FROM RecurringRule r WHERE r.userId = :userId", userId);
        stateService.wipe(userId);
        bulkDelete("DELETE FROM BlockKind k WHERE k.userId = :userId", userId);
        // Before the images: library_exercise_image references both the entry and the image.
        nativeDelete("DELETE FROM library_exercise_image WHERE library_exercise_id IN "
                + "(SELECT id FROM library_exercise WHERE user_id = :userId)", userId);
        bulkDelete("DELETE FROM LibraryExercise l WHERE l.userId = :userId", userId);
        bulkDelete("DELETE FROM ExerciseImage i WHERE i.userId = :userId", userId);
        nativeDelete("DELETE FROM interval_timer_step WHERE timer_id IN "
                + "(SELECT id FROM interval_timer WHERE user_id = :userId)", userId);
        bulkDelete("DELETE FROM IntervalTimer t WHERE t.userId = :userId", userId);
        bulkDelete("DELETE FROM SessionType t WHERE t.userId = :userId", userId);
    }

    /** What signs the user in or reaches them: tokens, invitations and the calendar feed. */
    private void deleteSignInData(Long userId) {
        bulkDelete("DELETE FROM PasswordResetToken t WHERE t.userId = :userId", userId);
        bulkDelete("DELETE FROM EmailChangeRequest r WHERE r.userId = :userId", userId);
        bulkDelete("DELETE FROM RefreshToken t WHERE t.user.id = :userId", userId);
        bulkDelete("DELETE FROM CalendarFeed f WHERE f.userId = :userId", userId);
        bulkDelete("DELETE FROM AccountRestoreToken t WHERE t.userId = :userId", userId);
        invitationRepository.deleteAllByUserId(userId);
    }

    private void bulkDelete(String jpql, Long userId) {
        entityManager.createQuery(jpql).setParameter("userId", userId).executeUpdate();
    }

    /** For element collections, which JPQL cannot delete from. */
    private void nativeDelete(String sql, Long userId) {
        entityManager.createNativeQuery(sql).setParameter("userId", userId).executeUpdate();
    }
}
