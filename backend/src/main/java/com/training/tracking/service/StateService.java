package com.training.tracking.service;

import com.training.tracking.domain.Block;
import com.training.tracking.domain.BlockKind;
import com.training.tracking.domain.Day;
import com.training.tracking.domain.Exercise;
import com.training.tracking.domain.ExerciseGroup;
import com.training.tracking.domain.ExerciseStep;
import com.training.tracking.domain.Session;
import com.training.tracking.domain.SessionRating;
import com.training.tracking.domain.SessionRatingId;
import com.training.tracking.domain.SessionValue;
import com.training.tracking.domain.SessionValueId;
import com.training.tracking.domain.SessionWarmup;
import com.training.tracking.domain.SessionWarmupId;
import com.training.tracking.domain.User;
import com.training.tracking.domain.WarmupItem;
import com.training.tracking.dto.BlockDto;
import com.training.tracking.dto.DayDto;
import com.training.tracking.dto.ExerciseDto;
import com.training.tracking.dto.ExerciseGroupDto;
import com.training.tracking.dto.ExerciseStepDto;
import com.training.tracking.dto.PlanDto;
import com.training.tracking.dto.RatingDto;
import com.training.tracking.dto.SessionDto;
import com.training.tracking.dto.StateDto;
import com.training.tracking.dto.StateRevisionDto;
import com.training.tracking.repository.BlockRepository;
import com.training.tracking.repository.DayRepository;
import com.training.tracking.repository.ExerciseRepository;
import com.training.tracking.repository.SessionRatingRepository;
import com.training.tracking.repository.SessionRepository;
import com.training.tracking.repository.SessionValueRepository;
import com.training.tracking.repository.SessionWarmupRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.repository.WarmupItemRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The whole state (plan + logs) for one user is saved as one blob, as the frontend's saveState
 * sends it. saveState wipes and re-inserts that user's rows rather than diffing — the data volume
 * per user is small.
 *
 * <p>Logs reference their plan by {@code day_key} rather than a FK, so the history survives both
 * the wipe-and-reinsert and the plan itself being deleted.
 *
 * <p>Each save bumps the user's {@code state_revision}. A save based on any other revision
 * is refused with 409: the client then reads the newer state and merges its own edits into it.
 */
@Service
public class StateService {

    private static final Set<String> VALID_SIDES = Set.of("B", "L", "R");
    private static final int MAX_VALUE_LENGTH = 64;
    /** Mirrors {@code session_rating.exercise_client_id}. */
    private static final int MAX_CLIENT_ID_LENGTH = 32;
    /** Mirror the CHECK on {@code session_value.reps}. */
    private static final int MIN_REPS = 1;
    private static final int MAX_REPS = 999;

    private final DayRepository dayRepository;
    private final BlockRepository blockRepository;
    private final ExerciseRepository exerciseRepository;
    private final WarmupItemRepository warmupItemRepository;
    private final SessionRepository sessionRepository;
    private final SessionWarmupRepository sessionWarmupRepository;
    private final SessionValueRepository sessionValueRepository;
    private final SessionRatingRepository sessionRatingRepository;
    private final ExerciseImageService exerciseImageService;
    private final IntervalTimerService intervalTimerService;
    private final ScheduleRefs scheduleRefs;
    private final BlockKindService blockKindService;
    private final UserRepository userRepository;

    public StateService(DayRepository dayRepository,
                         BlockRepository blockRepository,
                         ExerciseRepository exerciseRepository,
                         WarmupItemRepository warmupItemRepository,
                         SessionRepository sessionRepository,
                         SessionWarmupRepository sessionWarmupRepository,
                         SessionValueRepository sessionValueRepository,
                         SessionRatingRepository sessionRatingRepository,
                         ExerciseImageService exerciseImageService,
                         IntervalTimerService intervalTimerService,
                         ScheduleRefs scheduleRefs,
                         BlockKindService blockKindService,
                         UserRepository userRepository) {
        this.dayRepository = dayRepository;
        this.blockRepository = blockRepository;
        this.exerciseRepository = exerciseRepository;
        this.warmupItemRepository = warmupItemRepository;
        this.sessionRepository = sessionRepository;
        this.sessionWarmupRepository = sessionWarmupRepository;
        this.sessionValueRepository = sessionValueRepository;
        this.sessionRatingRepository = sessionRatingRepository;
        this.exerciseImageService = exerciseImageService;
        this.intervalTimerService = intervalTimerService;
        this.scheduleRefs = scheduleRefs;
        this.blockKindService = blockKindService;
        this.userRepository = userRepository;
    }

    /**
     * Repeatable read, so the revision and the rows come from one snapshot: a save committing
     * between the reads must not pair the new revision with the old rows.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StateDto getState(Long userId) {
        long revision = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED))
                .getStateRevision();
        List<String> warmup = warmupItemRepository.findAllByUserIdOrderByPosition(userId).stream()
                .map(WarmupItem::getText)
                .toList();
        List<Day> days = dayRepository.findAllByUserIdOrderByPosition(userId);
        List<Block> blocks = blockRepository.findAllByUserIdOrderByPosition(userId);
        List<Exercise> exercises = exerciseRepository.findAllByBlock_UserIdOrderByPosition(userId);
        Map<Long, UUID> typeExternalIds = scheduleRefs.sessionTypeExternalIds(userId);
        Map<Long, UUID> timerExternalIds = intervalTimerService.externalIds(userId);
        BlockKindService.Visible kinds = blockKindService.visible(userId);

        Map<Long, List<ExerciseDto>> exercisesByBlock = new LinkedHashMap<>();
        Map<Long, String> clientIdByExerciseId = new LinkedHashMap<>();
        for (Exercise ex : exercises) {
            exercisesByBlock.computeIfAbsent(ex.getBlock().getId(), k -> new ArrayList<>())
                    .add(toDto(ex, timerExternalIds));
            clientIdByExerciseId.put(ex.getId(), ex.getClientId());
        }

        Map<Long, List<BlockDto>> blocksByDay = new LinkedHashMap<>();
        for (Block b : blocks) {
            BlockKind kind = kinds.byId(b.getBlockKindId());
            blocksByDay.computeIfAbsent(b.getDay().getId(), k -> new ArrayList<>())
                    .add(new BlockDto(kind.getKindKey(), kind.getExternalId(), b.getName(),
                            exercisesByBlock.getOrDefault(b.getId(), List.of()), groupDtos(b)));
        }

        List<DayDto> dayDtos = days.stream()
                .map(d -> new DayDto(d.getDayKey(), d.getShortLabel(), typeExternalIds.get(d.getSessionTypeId()),
                        d.getTitle(),
                        blocksByDay.getOrDefault(d.getId(), List.of())))
                .toList();

        return new StateDto(new PlanDto(warmup, dayDtos), buildLogs(userId, clientIdByExerciseId), revision);
    }

    private List<SessionDto> buildLogs(Long userId, Map<Long, String> clientIdByExerciseId) {
        List<Session> sessions = sessionRepository.findAllByUserId(userId);
        if (sessions.isEmpty()) {
            return List.of();
        }

        Map<Long, List<Integer>> warmupBySession = new LinkedHashMap<>();
        for (SessionWarmup sw : sessionWarmupRepository.findAllBySession_UserId(userId)) {
            warmupBySession.computeIfAbsent(sw.getId().getSessionId(), k -> new ArrayList<>())
                    .add(sw.getId().getPosition());
        }

        Map<Long, List<SessionValue>> valuesBySession = new LinkedHashMap<>();
        for (SessionValue sv : sessionValueRepository.findAllBySession_UserId(userId)) {
            valuesBySession.computeIfAbsent(sv.getId().getSessionId(), k -> new ArrayList<>()).add(sv);
        }

        Map<Long, Map<String, RatingDto>> ratingsBySession = new LinkedHashMap<>();
        for (SessionRating sr : sessionRatingRepository.findAllBySession_UserId(userId)) {
            ratingsBySession.computeIfAbsent(sr.getId().getSessionId(), k -> new LinkedHashMap<>())
                    .put(sr.getId().getExerciseClientId(), new RatingDto(sr.getEffort(), sr.getStep()));
        }

        List<SessionDto> result = new ArrayList<>();
        for (Session s : sessions) {
            Map<Boolean, List<SessionValue>> byKind = valuesBySession.getOrDefault(s.getId(), List.of()).stream()
                    .collect(Collectors.partitioningBy(sv -> SessionValue.KIND_WARMUP.equals(sv.getId().getKind())));
            List<SessionValue> work = byKind.get(false);
            List<SessionValue> warmups = byKind.get(true);
            result.add(new SessionDto(
                    s.getSessionDate().toString(),
                    s.getDayKey(),
                    perSet(work, clientIdByExerciseId, SessionValue::getValue),
                    warmupFlags(warmupBySession.getOrDefault(s.getId(), List.of())),
                    repsOrNull(work, clientIdByExerciseId),
                    ratingsBySession.get(s.getId()),
                    warmups.isEmpty() ? null : perSet(warmups, clientIdByExerciseId, SessionValue::getValue),
                    repsOrNull(warmups, clientIdByExerciseId)));
        }
        return result;
    }

    /** The reps per set, or null when none of these sets has any. */
    private static Map<String, Map<String, List<String>>> repsOrNull(
            List<SessionValue> values, Map<Long, String> clientIdByExerciseId) {
        if (values.stream().allMatch(sv -> sv.getReps() == null)) {
            return null;
        }
        return perSet(values, clientIdByExerciseId, sv -> sv.getReps() == null ? "" : sv.getReps().toString());
    }

    /** Row presence means checked, so the flag list is only as long as its last checked position. */
    private static List<Boolean> warmupFlags(List<Integer> checkedPositions) {
        int size = checkedPositions.stream().mapToInt(Integer::intValue).max().orElse(-1) + 1;
        List<Boolean> warm = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            warm.add(false);
        }
        checkedPositions.forEach(pos -> warm.set(pos, true));
        return warm;
    }

    /** Exercise client id -> side -> one entry per set index, read from each row by {@code field}. */
    private static Map<String, Map<String, List<String>>> perSet(
            List<SessionValue> values, Map<Long, String> clientIdByExerciseId,
            Function<SessionValue, String> field) {
        Map<String, Map<String, List<String>>> vals = new LinkedHashMap<>();
        for (SessionValue sv : values) {
            String clientId = clientIdByExerciseId.get(sv.getId().getExerciseId());
            if (clientId == null) {
                continue; // exercise no longer exists in the current plan
            }
            List<String> setValues = vals
                    .computeIfAbsent(clientId, k -> new LinkedHashMap<>())
                    .computeIfAbsent(sv.getId().getSide(), k -> new ArrayList<>());
            int idx = sv.getId().getSetIndex();
            while (setValues.size() <= idx) {
                setValues.add("");
            }
            setValues.set(idx, field.apply(sv));
        }
        return vals;
    }

    private static List<ExerciseGroupDto> groupDtos(Block b) {
        if (b.getGroups().isEmpty()) {
            return null;
        }
        return b.getGroups().stream()
                .map(g -> new ExerciseGroupDto(g.getGroupKey(), g.getRestSec() == null ? null : (int) g.getRestSec()))
                .toList();
    }

    private static ExerciseDto toDto(Exercise e, Map<Long, UUID> timerExternalIds) {
        List<String> images = e.getImageIds().stream().map(UUID::toString).toList();
        List<ExerciseStepDto> steps = e.getSteps().stream()
                .map(st -> new ExerciseStepDto(st.getName(), st.getSets(), st.getReps(), st.getText(),
                        st.getTarget()))
                .toList();
        return new ExerciseDto(e.getClientId(), e.getName(), e.getType(), e.isUni(),
                e.getSets(), e.getSetsL(), e.getSetsR(), e.getReps(), e.getNote(), e.getDescription(),
                images.isEmpty() ? null : images, images.isEmpty() ? null : images.get(0),
                steps.isEmpty() ? null : steps, steps.isEmpty() ? null : e.getCurrentStep(),
                e.getTimerId() == null ? null : timerExternalIds.get(e.getTimerId()),
                e.getWarmupSets() == 0 ? null : (int) e.getWarmupSets(), e.getGroupKey(),
                e.getRestSec() == 0 ? null : (int) e.getRestSec());
    }

    @Transactional
    public StateRevisionDto saveState(Long userId, StateDto state) {
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (state.revision() != null && state.revision() != user.getStateRevision()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "state changed since revision "
                    + state.revision());
        }
        PlanDto plan = state.plan() == null ? new PlanDto(List.of(), List.of()) : state.plan();
        List<DayDto> dayDtos = plan.days() == null ? List.of() : plan.days();
        List<SessionDto> logDtos = state.logs() == null ? List.of() : state.logs();
        rejectAmbiguousKeys(dayDtos, logDtos);
        // A plan may only hang under a global type or one of this user's own.
        Map<UUID, Long> typeIds = new HashMap<>();
        dayDtos.stream().map(DayDto::sessionTypeId).distinct()
                .forEach(typeId -> typeIds.put(typeId, scheduleRefs.sessionType(userId, typeId).getId()));
        // And a block only under a default kind or one of this user's own.
        BlockKindService.Visible kinds = blockKindService.visible(userId);
        dayDtos.stream().flatMap(d -> nullToEmpty(d.blocks()).stream()).forEach(kinds::of);
        // Only the user's own pictures are kept: a stranger's id must not read their photo back out,
        // and one swept since the device picked it up must not refuse the whole save, which the
        // device would then send again and again.
        Set<UUID> imageIds = exerciseImageService.ownedIds(userId, referencedImageIds(dayDtos));
        Map<UUID, Long> timerIds = intervalTimerService.resolveOwned(userId, submittedExercises(dayDtos)
                .map(ExerciseDto::timerId).filter(Objects::nonNull).collect(Collectors.toSet()));
        // Read before the wipe: a client that predates reps sends none, and an installed PWA can run
        // that old code until its next reload. Its save would otherwise erase every rep count.
        Map<String, Short> carriedReps = logDtos.stream().anyMatch(l -> l.reps() == null)
                ? storedReps(userId) : Map.of();
        // The same holds for progression steps and ratings, which such a client knows nothing about.
        Map<String, StoredSteps> carriedSteps = submittedExercises(dayDtos).anyMatch(ex -> ex.steps() == null)
                ? storedSteps(userId) : Map.of();
        Map<String, Map<String, RatingDto>> carriedRatings = logDtos.stream().anyMatch(l -> l.ratings() == null)
                ? storedRatings(userId) : Map.of();
        // And for warm-up sets: both the planned count and the sets logged.
        Map<String, Short> carriedWarmupSets = submittedExercises(dayDtos).anyMatch(ex -> ex.warmupSets() == null)
                ? storedWarmupSets(userId) : Map.of();
        Map<String, LoggedSets> carriedWarmups = logDtos.stream().anyMatch(l -> l.warmupVals() == null)
                ? storedWarmups(userId) : Map.of();
        // And for the rest after each set.
        Map<String, Short> carriedRestSec = submittedExercises(dayDtos).anyMatch(ex -> ex.restSec() == null)
                ? storedRestSec(userId) : Map.of();
        // And for supersets and circuits, which such a client sends no block's groups for.
        Map<String, ExerciseGroup> carriedGroups = dayDtos.stream()
                .flatMap(d -> nullToEmpty(d.blocks()).stream()).anyMatch(b -> b.groups() == null)
                ? storedGroups(userId) : Map.of();

        wipe(userId);

        warmupItemRepository.saveAllAndFlush(toWarmupItems(userId, plan.warmup()));

        List<Day> days = new ArrayList<>();
        for (int i = 0; i < dayDtos.size(); i++) {
            days.add(toDay(userId, dayDtos.get(i), i, typeIds));
        }
        dayRepository.saveAllAndFlush(days);

        Map<String, Exercise> exerciseByClientId = saveBlocksAndExercises(userId, dayDtos, days, kinds, timerIds,
                imageIds, carriedSteps, carriedWarmupSets, carriedRestSec, carriedGroups);
        saveLogs(userId, logDtos, exerciseByClientId, carriedReps, carriedRatings, carriedWarmups);

        // After the exercises are back in place, so the surviving references are visible to the sweep.
        exerciseImageService.collectOrphans(userId);

        user.setStateRevision(user.getStateRevision() + 1);
        return new StateRevisionDto(user.getStateRevision());
    }

    /** Every image the submitted plan points at, in one pass, so ownership costs a single query. */
    private static Set<UUID> referencedImageIds(List<DayDto> dayDtos) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (DayDto day : dayDtos) {
            for (BlockDto block : nullToEmpty(day.blocks())) {
                for (ExerciseDto ex : nullToEmpty(block.ex())) {
                    for (String imageId : ex.images()) {
                        ids.add(ExerciseImageService.parseId(imageId));
                    }
                }
            }
        }
        return ids;
    }

    /**
     * Clears this user's plan and logs, children before parents. The order is explicit rather than
     * delegated to ON DELETE CASCADE so it holds whatever created the schema. Also the plan-and-logs
     * part of deleting an account (AdminUserService).
     */
    void wipe(Long userId) {
        sessionRatingRepository.deleteAllByUserId(userId);
        sessionValueRepository.deleteAllByUserId(userId);
        sessionWarmupRepository.deleteAllByUserId(userId);
        sessionRepository.deleteAllInBatch(sessionRepository.findAllByUserId(userId));
        exerciseRepository.deleteImageLinksByUserId(userId);
        exerciseRepository.deleteStepsByUserId(userId);
        exerciseRepository.deleteAllInBatch(exerciseRepository.findAllByBlock_UserIdOrderByPosition(userId));
        blockRepository.deleteGroupsByUserId(userId);
        blockRepository.deleteAllInBatch(blockRepository.findAllByUserIdOrderByPosition(userId));
        dayRepository.deleteAllInBatch(dayRepository.findAllByUserIdOrderByPosition(userId));
        warmupItemRepository.deleteAllInBatch(warmupItemRepository.findAllByUserIdOrderByPosition(userId));
    }

    /**
     * The client addresses plans and exercises by ids it generated itself, so a payload that reuses
     * one is ambiguous rather than merely invalid — reject it instead of silently keeping one of the
     * two and binding logged values to the wrong exercise.
     */
    private static void rejectAmbiguousKeys(List<DayDto> dayDtos, List<SessionDto> logDtos) {
        Set<String> dayIds = new HashSet<>();
        Set<String> exerciseIds = new HashSet<>();
        for (DayDto day : dayDtos) {
            if (!dayIds.add(day.id())) {
                throw badRequest("duplicate day id " + day.id());
            }
            for (BlockDto block : nullToEmpty(day.blocks())) {
                for (ExerciseDto ex : nullToEmpty(block.ex())) {
                    if (!exerciseIds.add(ex.id())) {
                        throw badRequest("duplicate exercise id " + ex.id());
                    }
                }
            }
        }
        Set<String> logKeys = new HashSet<>();
        for (SessionDto log : logDtos) {
            if (!logKeys.add(log.date() + "/" + log.dayId())) {
                throw badRequest("duplicate log for " + log.date() + " / " + log.dayId());
            }
        }
    }

    private Map<String, Exercise> saveBlocksAndExercises(Long userId, List<DayDto> dayDtos, List<Day> days,
                                                         BlockKindService.Visible kinds,
                                                         Map<UUID, Long> timerIds, Set<UUID> imageIds,
                                                         Map<String, StoredSteps> carriedSteps,
                                                         Map<String, Short> carriedWarmupSets,
                                                         Map<String, Short> carriedRestSec,
                                                         Map<String, ExerciseGroup> carriedGroups) {
        Map<String, Day> dayByKey = new LinkedHashMap<>();
        days.forEach(d -> dayByKey.put(d.getDayKey(), d));

        List<Block> blocks = new ArrayList<>();
        List<List<ExerciseDto>> exercisesPerBlock = new ArrayList<>();
        List<BlockGroups> groupsPerBlock = new ArrayList<>();
        for (DayDto d : dayDtos) {
            List<BlockDto> dayBlocks = nullToEmpty(d.blocks());
            for (int i = 0; i < dayBlocks.size(); i++) {
                BlockDto bDto = dayBlocks.get(i);
                Block block = new Block();
                block.setUserId(userId);
                block.setDay(dayByKey.get(d.id()));
                block.setBlockKindId(kinds.of(bDto).getId());
                block.setName(bDto.name());
                block.setPosition(i);
                BlockGroups groups = bDto.groups() != null
                        ? submittedGroups(bDto) : carriedGroups(nullToEmpty(bDto.ex()), carriedGroups);
                block.setGroups(new ArrayList<>(groups.groups()));
                blocks.add(block);
                exercisesPerBlock.add(nullToEmpty(bDto.ex()));
                groupsPerBlock.add(groups);
            }
        }
        blockRepository.saveAllAndFlush(blocks);

        List<Exercise> exercises = new ArrayList<>();
        for (int bi = 0; bi < blocks.size(); bi++) {
            List<ExerciseDto> exDtos = exercisesPerBlock.get(bi);
            for (int i = 0; i < exDtos.size(); i++) {
                Exercise exercise = toExercise(exDtos.get(i), blocks.get(bi), i, timerIds, imageIds,
                        carriedSteps, carriedWarmupSets, carriedRestSec);
                exercise.setGroupKey(groupsPerBlock.get(bi).membership().get(exDtos.get(i).id()));
                exercises.add(exercise);
            }
        }
        exerciseRepository.saveAllAndFlush(exercises);

        Map<String, Exercise> byClientId = new LinkedHashMap<>();
        exercises.forEach(ex -> byClientId.put(ex.getClientId(), ex));
        return byClientId;
    }

    /** A block's groups, and the group key of each exercise client id that is in one. */
    private record BlockGroups(List<ExerciseGroup> groups, Map<String, String> membership) { }

    /** The groups an up-to-date client sent; any that the editor could not have produced is refused. */
    private static BlockGroups submittedGroups(BlockDto block) {
        List<ExerciseDto> exDtos = nullToEmpty(block.ex());
        Map<String, ExerciseGroup> byKey = new LinkedHashMap<>();
        for (ExerciseGroupDto g : block.groups()) {
            Short restSec = g.restSec() == null ? null : g.restSec().shortValue();
            if (byKey.put(g.id(), new ExerciseGroup(g.id(), restSec)) != null) {
                throw badRequest("duplicate group id " + g.id());
            }
        }
        Map<String, String> membership = new HashMap<>();
        for (ExerciseDto ex : exDtos) {
            if (ex.groupId() == null) {
                continue;
            }
            if (!byKey.containsKey(ex.groupId())) {
                throw badRequest("exercise " + ex.id() + " is in unknown group " + ex.groupId());
            }
            membership.put(ex.id(), ex.groupId());
        }
        for (String key : byKey.keySet()) {
            String problem = groupProblem(exDtos, membership, key);
            if (problem != null) {
                throw badRequest(problem);
            }
        }
        return new BlockGroups(List.copyOf(byKey.values()), membership);
    }

    /**
     * The stored groups for a block a client that predates them sent. Its edits may have split a
     * group up or changed a member's sets; such a group is dropped rather than the save refused.
     */
    private static BlockGroups carriedGroups(List<ExerciseDto> exDtos, Map<String, ExerciseGroup> stored) {
        Map<String, ExerciseGroup> byKey = new LinkedHashMap<>();
        Map<String, String> membership = new HashMap<>();
        for (ExerciseDto ex : exDtos) {
            ExerciseGroup group = stored.get(ex.id());
            if (group != null) {
                byKey.putIfAbsent(group.getGroupKey(), group);
                membership.put(ex.id(), group.getGroupKey());
            }
        }
        byKey.keySet().removeIf(key -> groupProblem(exDtos, membership, key) != null);
        membership.values().retainAll(byKey.keySet());
        return new BlockGroups(List.copyOf(byKey.values()), membership);
    }

    /**
     * Why a group can't be done in turns, or null: it needs two or more members next to each other,
     * none of them an interval exercise (which runs a timer of its own), with one set count each side.
     */
    private static String groupProblem(List<ExerciseDto> exDtos, Map<String, String> membership, String key) {
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < exDtos.size(); i++) {
            if (key.equals(membership.get(exDtos.get(i).id()))) {
                positions.add(i);
            }
        }
        if (positions.size() < 2) {
            return "group " + key + " needs at least two exercises";
        }
        if (positions.get(positions.size() - 1) - positions.get(0) + 1 != positions.size()) {
            return "the exercises of group " + key + " must follow each other";
        }
        Set<Integer> setCounts = new HashSet<>();
        for (int i : positions) {
            ExerciseDto ex = exDtos.get(i);
            if (Exercise.TYPE_INTERVAL.equals(ex.type())) {
                return "interval exercise " + ex.id() + " can't be in a group";
            }
            if (ex.uni() && !Objects.equals(ex.setsL(), ex.setsR())) {
                return "exercise " + ex.id() + " of group " + key + " needs the same sets on both sides";
            }
            setCounts.add(ex.uni() ? ex.setsL() : ex.sets());
        }
        if (setCounts.size() != 1) {
            return "the exercises of group " + key + " need the same number of sets";
        }
        return null;
    }

    private void saveLogs(Long userId, List<SessionDto> logDtos, Map<String, Exercise> exerciseByClientId,
                          Map<String, Short> carriedReps, Map<String, Map<String, RatingDto>> carriedRatings,
                          Map<String, LoggedSets> carriedWarmups) {
        List<Session> sessions = new ArrayList<>();
        for (SessionDto logDto : logDtos) {
            Session session = new Session();
            session.setUserId(userId);
            session.setSessionDate(ScheduleRefs.parseDate(logDto.date()));
            session.setDayKey(logDto.dayId());
            sessions.add(session);
        }
        sessionRepository.saveAllAndFlush(sessions);

        List<SessionWarmup> sessionWarmups = new ArrayList<>();
        List<SessionValue> sessionValues = new ArrayList<>();
        List<SessionRating> sessionRatings = new ArrayList<>();
        for (int i = 0; i < logDtos.size(); i++) {
            SessionDto logDto = logDtos.get(i);
            collectWarmups(logDto, sessions.get(i), sessionWarmups);
            collectValues(logDto, sessions.get(i), exerciseByClientId, carriedReps, carriedWarmups, sessionValues);
            collectRatings(logDto.ratings() != null ? logDto.ratings()
                            : carriedRatings.getOrDefault(logKey(logDto.date(), logDto.dayId()), Map.of()),
                    sessions.get(i), sessionRatings);
        }
        sessionWarmupRepository.saveAllAndFlush(sessionWarmups);
        sessionValueRepository.saveAllAndFlush(sessionValues);
        sessionRatingRepository.saveAllAndFlush(sessionRatings);
    }

    private List<WarmupItem> toWarmupItems(Long userId, List<String> warmup) {
        List<String> texts = nullToEmpty(warmup);
        List<WarmupItem> items = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            WarmupItem item = new WarmupItem();
            item.setUserId(userId);
            item.setPosition(i);
            item.setText(texts.get(i));
            items.add(item);
        }
        return items;
    }

    private Day toDay(Long userId, DayDto d, int position, Map<UUID, Long> typeIds) {
        Day day = new Day();
        day.setUserId(userId);
        day.setDayKey(d.id());
        day.setShortLabel(d.shortLabel());
        day.setSessionTypeId(typeIds.get(d.sessionTypeId()));
        day.setTitle(d.title());
        day.setPosition(position);
        return day;
    }

    private Exercise toExercise(ExerciseDto ex, Block block, int position, Map<UUID, Long> timerIds,
                                Set<UUID> imageIds,
                                Map<String, StoredSteps> carriedSteps, Map<String, Short> carriedWarmupSets,
                                Map<String, Short> carriedRestSec) {
        Exercise entity = new Exercise();
        entity.setClientId(ex.id());
        entity.setBlock(block);
        entity.setName(ex.name());
        entity.setType(ex.type());
        entity.setUni(ex.uni());
        entity.setSets(ex.sets());
        entity.setSetsL(ex.setsL());
        entity.setSetsR(ex.setsR());
        entity.setWarmupSets(ex.warmupSets() != null ? ex.warmupSets().shortValue()
                : carriedWarmupSets.getOrDefault(ex.id(), (short) 0));
        entity.setRestSec(ex.restSec() != null ? ex.restSec().shortValue()
                : carriedRestSec.getOrDefault(ex.id(), (short) 0));
        entity.setReps(ex.reps());
        entity.setNote(ex.note());
        entity.setDescription(ex.desc());
        entity.setImageIds(new ArrayList<>(
                ex.images().stream().map(ExerciseImageService::parseId).filter(imageIds::contains).toList()));
        if (ex.steps() != null) {
            entity.setSteps(new ArrayList<>(ex.steps().stream()
                    .map(st -> new ExerciseStep(st.name(), st.sets(), st.reps(), st.text(), st.target()))
                    .toList()));
            entity.setCurrentStep(currentStep(ex));
        } else {
            StoredSteps stored = carriedSteps.get(ex.id());
            if (stored != null) {
                entity.setSteps(new ArrayList<>(stored.steps()));
                entity.setCurrentStep(stored.current());
            }
        }
        entity.setTimerId(ex.timerId() == null ? null : timerIds.get(ex.timerId()));
        entity.setPosition(position);
        return entity;
    }

    /** The step an exercise is at: null without steps, the first one when the client sent none. */
    private static Integer currentStep(ExerciseDto ex) {
        if (ex.steps().isEmpty()) {
            return null;
        }
        int step = ex.step() == null ? 0 : ex.step();
        if (step >= ex.steps().size()) {
            throw badRequest("step " + step + " is out of range for exercise " + ex.id());
        }
        return step;
    }

    private void collectWarmups(SessionDto logDto, Session session, List<SessionWarmup> out) {
        List<Boolean> warm = nullToEmpty(logDto.warm());
        for (int pos = 0; pos < warm.size(); pos++) {
            if (Boolean.TRUE.equals(warm.get(pos))) {
                SessionWarmup sw = new SessionWarmup();
                sw.setId(new SessionWarmupId(session.getId(), pos));
                sw.setSession(session);
                out.add(sw);
            }
        }
    }

    /**
     * The stored rep counts, keyed by everything that identifies their set plus its value: carried
     * over only while the set still holds the value the reps were logged with.
     */
    private Map<String, Short> storedReps(Long userId) {
        Map<String, Short> reps = new HashMap<>();
        for (SessionValue sv : sessionValueRepository.findAllBySession_UserIdAndRepsNotNull(userId)) {
            if (SessionValue.KIND_WARMUP.equals(sv.getId().getKind())) {
                continue; // warm-ups number apart from the working sets; storedWarmups carries them
            }
            Session s = sv.getSession();
            reps.put(setKey(s.getSessionDate().toString(), s.getDayKey(), sv.getExercise().getClientId(),
                    sv.getId().getSide(), sv.getId().getSetIndex(), sv.getValue()), sv.getReps());
        }
        return reps;
    }

    private record StoredSteps(List<ExerciseStep> steps, Integer current) { }

    /**
     * The stored progression per exercise client id. Copied out before the wipe: the collection
     * cannot be loaded lazily once its rows are gone.
     */
    private Map<String, StoredSteps> storedSteps(Long userId) {
        Map<String, StoredSteps> byClientId = new HashMap<>();
        for (Exercise ex : exerciseRepository.findAllByBlock_UserIdOrderByPosition(userId)) {
            byClientId.put(ex.getClientId(), new StoredSteps(List.copyOf(ex.getSteps()), ex.getCurrentStep()));
        }
        return byClientId;
    }

    /** The stored planned warm-up count per exercise client id, for those that have any. */
    private Map<String, Short> storedWarmupSets(Long userId) {
        Map<String, Short> byClientId = new HashMap<>();
        for (Exercise ex : exerciseRepository.findAllByBlock_UserIdOrderByPosition(userId)) {
            if (ex.getWarmupSets() > 0) {
                byClientId.put(ex.getClientId(), ex.getWarmupSets());
            }
        }
        return byClientId;
    }

    /** The stored rest per exercise client id, for those that have one. */
    private Map<String, Short> storedRestSec(Long userId) {
        Map<String, Short> byClientId = new HashMap<>();
        for (Exercise ex : exerciseRepository.findAllByBlock_UserIdOrderByPosition(userId)) {
            if (ex.getRestSec() > 0) {
                byClientId.put(ex.getClientId(), ex.getRestSec());
            }
        }
        return byClientId;
    }

    /** The stored group of each exercise client id that is in one. */
    private Map<String, ExerciseGroup> storedGroups(Long userId) {
        Map<String, ExerciseGroup> byClientId = new HashMap<>();
        for (Exercise ex : exerciseRepository.findAllByBlock_UserIdOrderByPosition(userId)) {
            if (ex.getGroupKey() == null) {
                continue;
            }
            ex.getBlock().getGroups().stream()
                    .filter(g -> g.getGroupKey().equals(ex.getGroupKey()))
                    .findFirst()
                    .ifPresent(g -> byClientId.put(ex.getClientId(), new ExerciseGroup(g.getGroupKey(), g.getRestSec())));
        }
        return byClientId;
    }

    /** Logged sets of one kind in the shape the client sends them: values, and reps per set. */
    private record LoggedSets(Map<String, Map<String, List<String>>> vals,
                              Map<String, Map<String, List<String>>> reps) {
        static final LoggedSets NONE = new LoggedSets(Map.of(), Map.of());
    }

    /** The stored warm-up sets, per workout as {@link #logKey} names it. */
    private Map<String, LoggedSets> storedWarmups(Long userId) {
        Map<Long, List<SessionValue>> bySession = new HashMap<>();
        Map<Long, String> clientIdByExerciseId = new HashMap<>();
        for (SessionValue sv : sessionValueRepository.findAllBySession_UserIdAndId_Kind(userId,
                SessionValue.KIND_WARMUP)) {
            bySession.computeIfAbsent(sv.getId().getSessionId(), k -> new ArrayList<>()).add(sv);
            clientIdByExerciseId.put(sv.getId().getExerciseId(), sv.getExercise().getClientId());
        }
        Map<String, LoggedSets> warmups = new HashMap<>();
        for (List<SessionValue> values : bySession.values()) {
            Session s = values.get(0).getSession();
            Map<String, Map<String, List<String>>> reps = repsOrNull(values, clientIdByExerciseId);
            warmups.put(logKey(s.getSessionDate().toString(), s.getDayKey()), new LoggedSets(
                    perSet(values, clientIdByExerciseId, SessionValue::getValue), reps == null ? Map.of() : reps));
        }
        return warmups;
    }

    /** The stored ratings, per workout as {@link #logKey} names it, then per exercise client id. */
    private Map<String, Map<String, RatingDto>> storedRatings(Long userId) {
        Map<String, Map<String, RatingDto>> ratings = new HashMap<>();
        for (SessionRating sr : sessionRatingRepository.findAllBySession_UserId(userId)) {
            Session s = sr.getSession();
            ratings.computeIfAbsent(logKey(s.getSessionDate().toString(), s.getDayKey()), k -> new HashMap<>())
                    .put(sr.getId().getExerciseClientId(), new RatingDto(sr.getEffort(), sr.getStep()));
        }
        return ratings;
    }

    private static String logKey(String date, String dayKey) {
        return date + "\u0000" + dayKey;
    }

    private static String setKey(String date, String dayKey, String clientId, String side, int setIdx,
                                 String value) {
        return String.join("\u0000", date, dayKey, clientId, side, Integer.toString(setIdx), value);
    }

    /** The reps logged for one set, or null; anything but a whole number from 1 to 999 is refused. */
    private static Short parseReps(Map<String, Map<String, List<String>>> reps, String clientId, String side,
                                   int setIdx) {
        List<String> perSet = reps.getOrDefault(clientId, Map.of()).get(side);
        String raw = perSet == null || setIdx >= perSet.size() ? null : perSet.get(setIdx);
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(raw);
            if (parsed >= MIN_REPS && parsed <= MAX_REPS) {
                return (short) parsed;
            }
        } catch (NumberFormatException ignored) {
            // falls through to the same refusal as an out-of-range count
        }
        throw badRequest("reps must be a whole number from " + MIN_REPS + " to " + MAX_REPS + ", got " + raw);
    }

    /**
     * The working sets, then the warm-up sets. A client that predates warm-ups sends neither of their
     * fields and gets the stored ones carried over; one that knows them sends their reps alongside, so
     * only working sets ever fall back on {@code carriedReps}.
     */
    private void collectValues(SessionDto logDto, Session session, Map<String, Exercise> exerciseByClientId,
                                Map<String, Short> carriedReps, Map<String, LoggedSets> carriedWarmups,
                                List<SessionValue> out) {
        collectSets(session, SessionValue.KIND_WORK, logDto.vals(), logDto.reps(), exerciseByClientId,
                (clientId, side, setIdx, value) -> carriedReps.get(
                        setKey(logDto.date(), logDto.dayId(), clientId, side, setIdx, value)), out);
        LoggedSets warmups = logDto.warmupVals() != null
                ? new LoggedSets(logDto.warmupVals(), logDto.warmupReps() == null ? Map.of() : logDto.warmupReps())
                : carriedWarmups.getOrDefault(logKey(logDto.date(), logDto.dayId()), LoggedSets.NONE);
        collectSets(session, SessionValue.KIND_WARMUP, warmups.vals(), warmups.reps(), exerciseByClientId,
                (clientId, side, setIdx, value) -> null, out);
    }

    /** The reps of a set whose workout came without any, looked up by what identifies the set. */
    @FunctionalInterface
    private interface CarriedReps {
        Short of(String clientId, String side, int setIdx, String value);
    }

    private void collectSets(Session session, String kind, Map<String, Map<String, List<String>>> sets,
                             Map<String, Map<String, List<String>>> reps, Map<String, Exercise> exerciseByClientId,
                             CarriedReps carriedReps, List<SessionValue> out) {
        Map<String, Map<String, List<String>>> vals = sets == null ? Map.of() : sets;
        for (Map.Entry<String, Map<String, List<String>>> exEntry : vals.entrySet()) {
            Exercise exercise = exerciseByClientId.get(exEntry.getKey());
            if (exercise == null) {
                continue; // exercise no longer exists in the submitted plan
            }
            for (Map.Entry<String, List<String>> sideEntry : exEntry.getValue().entrySet()) {
                String side = sideEntry.getKey();
                if (!VALID_SIDES.contains(side)) {
                    throw badRequest("side must be one of " + VALID_SIDES + ", got " + side);
                }
                List<String> setValues = nullToEmpty(sideEntry.getValue());
                for (int setIdx = 0; setIdx < setValues.size(); setIdx++) {
                    String value = setValues.get(setIdx);
                    if (value == null || value.isEmpty()) {
                        continue;
                    }
                    if (value.length() > MAX_VALUE_LENGTH) {
                        throw badRequest("logged value must be at most " + MAX_VALUE_LENGTH + " characters");
                    }
                    SessionValue sv = new SessionValue();
                    sv.setId(new SessionValueId(session.getId(), exercise.getId(), side, kind, setIdx));
                    sv.setSession(session);
                    sv.setExercise(exercise);
                    sv.setValue(value);
                    sv.setReps(reps != null
                            ? parseReps(reps, exEntry.getKey(), side, setIdx)
                            : carriedReps.of(exEntry.getKey(), side, setIdx, value));
                    out.add(sv);
                }
            }
        }
    }

    private void collectRatings(Map<String, RatingDto> ratings, Session session, List<SessionRating> out) {
        for (Map.Entry<String, RatingDto> entry : ratings.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            if (entry.getKey().length() > MAX_CLIENT_ID_LENGTH) {
                throw badRequest("exercise id must be at most " + MAX_CLIENT_ID_LENGTH + " characters");
            }
            SessionRating sr = new SessionRating();
            sr.setId(new SessionRatingId(session.getId(), entry.getKey()));
            sr.setSession(session);
            sr.setEffort(entry.getValue().effort());
            sr.setStep(entry.getValue().step());
            out.add(sr);
        }
    }

    /** Every submitted exercise, across all plans and blocks. */
    private static Stream<ExerciseDto> submittedExercises(List<DayDto> dayDtos) {
        return dayDtos.stream()
                .flatMap(d -> nullToEmpty(d.blocks()).stream())
                .flatMap(b -> nullToEmpty(b.ex()).stream());
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
