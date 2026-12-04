package com.training.tracking.service;

import com.training.tracking.domain.IntervalTimer;
import com.training.tracking.domain.TimerStep;
import com.training.tracking.dto.IntervalTimerDto;
import com.training.tracking.dto.IntervalTimerRequest;
import com.training.tracking.dto.TimerStepDto;
import com.training.tracking.repository.ExerciseRepository;
import com.training.tracking.repository.IntervalTimerRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class IntervalTimerService {

    private final IntervalTimerRepository timerRepository;
    private final ExerciseRepository exerciseRepository;

    public IntervalTimerService(IntervalTimerRepository timerRepository, ExerciseRepository exerciseRepository) {
        this.timerRepository = timerRepository;
        this.exerciseRepository = exerciseRepository;
    }

    @Transactional(readOnly = true)
    public List<IntervalTimerDto> listTimers(Long userId) {
        return timerRepository.findAllByUserIdOrderById(userId).stream()
                .map(IntervalTimerService::toDto)
                .toList();
    }

    @Transactional
    public IntervalTimerDto createTimer(Long userId, IntervalTimerRequest request) {
        IntervalTimer timer = new IntervalTimer();
        timer.setUserId(userId);
        apply(timer, request);
        return toDto(timerRepository.save(timer));
    }

    @Transactional
    public IntervalTimerDto updateTimer(Long userId, UUID timerId, IntervalTimerRequest request) {
        IntervalTimer timer = owned(userId, timerId);
        apply(timer, request);
        return toDto(timer);
    }

    /** The exercises that ran this timer stay in the plan, without one. */
    @Transactional
    public void deleteTimer(Long userId, UUID timerId) {
        IntervalTimer timer = owned(userId, timerId);
        exerciseRepository.clearTimer(timer.getId());
        timerRepository.delete(timer);
    }

    /**
     * The internal id of each of these timers, refusing a plan that links one this user doesn't own,
     * so one account can't run another's.
     */
    public Map<UUID, Long> resolveOwned(Long userId, Collection<UUID> externalIds) {
        if (externalIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Long> owned = timerRepository.findOwned(userId, externalIds).stream()
                .collect(Collectors.toMap(IntervalTimer::getExternalId, IntervalTimer::getId));
        for (UUID id : externalIds) {
            if (!owned.containsKey(id)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown timer " + id);
            }
        }
        return owned;
    }

    /** The external id of every timer this user owns, to name them in the plan the client reads. */
    public Map<Long, UUID> externalIds(Long userId) {
        return timerRepository.findAllByUserIdOrderById(userId).stream()
                .collect(Collectors.toMap(IntervalTimer::getId, IntervalTimer::getExternalId));
    }

    /** Someone else's timer reads as not found, like one that doesn't exist. */
    private IntervalTimer owned(Long userId, UUID timerId) {
        return timerRepository.findByExternalIdAndUserId(timerId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "timer not found"));
    }

    private static void apply(IntervalTimer timer, IntervalTimerRequest request) {
        timer.setName(request.name().strip());
        timer.setPrepareSec(request.prepareSec());
        timer.setSteps(new ArrayList<>(request.steps().stream()
                .map(s -> new TimerStep(s.workSec(), s.restSec(), stepName(s.name())))
                .toList()));
    }

    /** A blank name is no name, so the run screen falls back to the plain phase label. */
    private static String stepName(String name) {
        return name == null || name.isBlank() ? null : name.strip();
    }

    private static IntervalTimerDto toDto(IntervalTimer timer) {
        return new IntervalTimerDto(timer.getExternalId(), timer.getName(), timer.getPrepareSec(),
                timer.getSteps().stream()
                        .map(s -> new TimerStepDto(s.getWorkSec(), s.getRestSec(), s.getName()))
                        .toList());
    }
}
