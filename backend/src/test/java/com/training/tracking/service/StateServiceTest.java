package com.training.tracking.service;

import com.training.tracking.domain.ExerciseImage;
import com.training.tracking.domain.SessionType;
import com.training.tracking.domain.User;
import com.training.tracking.dto.BlockDto;
import com.training.tracking.dto.DayDto;
import com.training.tracking.dto.ExerciseDto;
import com.training.tracking.dto.ExerciseGroupDto;
import com.training.tracking.dto.ExerciseStepDto;
import com.training.tracking.dto.PlanDto;
import com.training.tracking.dto.RatingDto;
import com.training.tracking.dto.SessionDto;
import com.training.tracking.dto.StateDto;
import com.training.tracking.repository.ExerciseImageRepository;
import com.training.tracking.repository.SessionTypeRepository;
import com.training.tracking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class StateServiceTest {

    @Autowired
    private StateService stateService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ExerciseImageRepository exerciseImageRepository;

    @Autowired
    private SessionTypeRepository sessionTypeRepository;

    @Autowired
    private SessionTypeService sessionTypeService;

    private Long userId;

    /** A type of this user's own, since the test schema carries none of the seeded defaults. */
    private UUID typeId;

    @BeforeEach
    void createUser() {
        User user = new User();
        user.setEmail("state-" + Instant.now().toEpochMilli() + "-" + System.nanoTime() + "@example.com");
        user.setPasswordHash("hash");
        user.setCreatedAt(Instant.now());
        userRepository.save(user);
        userId = user.getId();
        typeId = customType(userId, "Kraft");
    }

    private UUID customType(Long owner, String label) {
        SessionType type = new SessionType();
        type.setUserId(owner);
        type.setLabel(label);
        type.setCreatedAt(Instant.now());
        return sessionTypeRepository.save(type).getExternalId();
    }

    private static ExerciseDto exercise(String id, String name, String... imageIds) {
        return new ExerciseDto(id, name, "kg", false, 3, null, null, "8", "Notiz", "Anleitung",
                imageIds.length == 0 ? null : List.of(imageIds), null, null, null, null, null, null, null);
    }

    private DayDto day(String id, ExerciseDto... exercises) {
        return groupedDay(id, null, exercises);
    }

    private DayDto groupedDay(String id, List<ExerciseGroupDto> groups, ExerciseDto... exercises) {
        return new DayDto(id, id.toUpperCase(), typeId, "Plan " + id,
                List.of(new BlockDto("kraft", null, "Hauptblock", List.of(exercises), groups)));
    }

    private static StateDto state(List<DayDto> days, List<SessionDto> logs) {
        return new StateDto(new PlanDto(List.of("Hüfte kreisen"), days), logs, null);
    }

    @Test
    void roundTripsAPlanWithItsLoggedValues() {
        SessionDto log = new SessionDto("2026-08-20", "mo",
                Map.of("ex1", Map.of("B", List.of("60", "62", ""))), List.of(true, false), null, null, null, null);
        stateService.saveState(userId, state(List.of(day("mo", exercise("ex1", "Kniebeuge"))), List.of(log)));

        StateDto loaded = stateService.getState(userId);

        assertThat(loaded.plan().warmup()).containsExactly("Hüfte kreisen");
        assertThat(loaded.plan().days()).hasSize(1);
        DayDto loadedDay = loaded.plan().days().get(0);
        assertThat(loadedDay.id()).isEqualTo("mo");
        assertThat(loadedDay.sessionTypeId()).isEqualTo(typeId);
        assertThat(loadedDay.blocks().get(0).kind()).isEqualTo("kraft");
        assertThat(loadedDay.blocks().get(0).ex().get(0).name()).isEqualTo("Kniebeuge");

        assertThat(loaded.logs()).hasSize(1);
        SessionDto loadedLog = loaded.logs().get(0);
        assertThat(loadedLog.date()).isEqualTo("2026-08-20");
        assertThat(loadedLog.dayId()).isEqualTo("mo");
        // The trailing blank is not stored, so it does not come back.
        assertThat(loadedLog.vals().get("ex1").get("B")).containsExactly("60", "62");
        assertThat(loadedLog.warm()).containsExactly(true);
    }

    @Test
    void aBrandNewUserGetsAnEmptyPlanRatherThanNull() {
        StateDto loaded = stateService.getState(userId);

        assertThat(loaded.plan().days()).isEmpty();
        assertThat(loaded.plan().warmup()).isEmpty();
        assertThat(loaded.logs()).isEmpty();
        assertThat(loaded.revision()).isZero();
    }

    @Test
    void everySaveBumpsTheRevision() {
        long first = stateService.saveState(userId, based(state(List.of(), List.of()), 0)).revision();
        long second = stateService.saveState(userId, based(state(List.of(), List.of()), first)).revision();

        assertThat(first).isEqualTo(1);
        assertThat(second).isEqualTo(2);
        assertThat(stateService.getState(userId).revision()).isEqualTo(2);
    }

    /** A device that was offline still holds the revision it loaded; its save must not win. */
    @Test
    void aSaveBasedOnAnOlderRevisionIsRefusedAndChangesNothing() {
        stateService.saveState(userId, based(state(List.of(day("mo")), List.of()), 0));

        assertThatThrownBy(() -> stateService.saveState(userId,
                based(state(List.of(day("di")), List.of()), 0)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        StateDto loaded = stateService.getState(userId);
        assertThat(loaded.plan().days()).extracting(DayDto::id).containsExactly("mo");
        assertThat(loaded.revision()).isEqualTo(1);
    }

    /** An installed PWA can run code from before revisions until its next reload. */
    @Test
    void aSaveWithoutARevisionIsStillAcceptedAndCounted() {
        stateService.saveState(userId, based(state(List.of(), List.of()), 0));

        long revision = stateService.saveState(userId, state(List.of(day("mo")), List.of())).revision();

        assertThat(revision).isEqualTo(2);
        assertThat(stateService.getState(userId).plan().days()).extracting(DayDto::id).containsExactly("mo");
    }

    private static StateDto based(StateDto state, long revision) {
        return new StateDto(state.plan(), state.logs(), revision);
    }

    /**
     * "Alle Pläne löschen" sends the emptied plan together with the logs that were already there.
     * That used to fail the sessions.day_id NOT NULL constraint and roll the whole save back.
     */
    @Test
    void deletingEveryPlanKeepsTheHistory() {
        SessionDto log = new SessionDto("2026-08-20", "mo",
                Map.of("ex1", Map.of("B", List.of("60"))), List.of(true), null, null, null, null);
        stateService.saveState(userId, state(List.of(day("mo", exercise("ex1", "Kniebeuge"))), List.of(log)));

        stateService.saveState(userId, state(List.of(), List.of(log)));

        StateDto loaded = stateService.getState(userId);
        assertThat(loaded.plan().days()).isEmpty();
        assertThat(loaded.logs()).hasSize(1);
        assertThat(loaded.logs().get(0).dayId()).isEqualTo("mo");
        // The exercise the values hung off is gone, so only the entry itself survives.
        assertThat(loaded.logs().get(0).vals()).isEmpty();
        assertThat(loaded.logs().get(0).warm()).containsExactly(true);
    }

    @Test
    void editingThePlanKeepsValuesAttachedToTheirExercise() {
        SessionDto log = new SessionDto("2026-08-20", "mo",
                Map.of("ex1", Map.of("B", List.of("60"))), List.of(), null, null, null, null);
        stateService.saveState(userId, state(List.of(day("mo", exercise("ex1", "Kniebeuge"))), List.of(log)));

        // Same exercise id, renamed, plus a new sibling — the shape of a normal plan edit.
        stateService.saveState(userId, state(
                List.of(day("mo", exercise("ex1", "Frontkniebeuge"), exercise("ex2", "Rudern"))),
                List.of(log)));

        StateDto loaded = stateService.getState(userId);
        assertThat(loaded.plan().days().get(0).blocks().get(0).ex())
                .extracting(ExerciseDto::name)
                .containsExactly("Frontkniebeuge", "Rudern");
        assertThat(loaded.logs().get(0).vals().get("ex1").get("B")).containsExactly("60");
    }

    @Test
    void logsForAPlanThatNoLongerExistsAreStillReadable() {
        SessionDto orphan = new SessionDto("2026-08-20", "geloescht", Map.of(), List.of(), null, null, null, null);
        stateService.saveState(userId, state(List.of(day("mo")), List.of(orphan)));

        StateDto loaded = stateService.getState(userId);
        assertThat(loaded.logs()).hasSize(1);
        assertThat(loaded.logs().get(0).dayId()).isEqualTo("geloescht");
    }

    @Test
    void rejectsTwoPlansSharingAnId() {
        assertThatThrownBy(() -> stateService.saveState(userId, state(List.of(day("mo"), day("mo")), List.of())))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    /** Values are addressed by exercise id, so a reused id would bind them to the wrong exercise. */
    @Test
    void rejectsTwoExercisesSharingAnId() {
        StateDto ambiguous = state(
                List.of(day("mo", exercise("dup", "Kniebeuge")), day("di", exercise("dup", "Rudern"))),
                List.of());

        assertThatThrownBy(() -> stateService.saveState(userId, ambiguous))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void rejectsTwoLogsForTheSameDayAndDate() {
        SessionDto log = new SessionDto("2026-08-20", "mo", Map.of(), List.of(), null, null, null, null);

        assertThatThrownBy(() -> stateService.saveState(userId, state(List.of(day("mo")), List.of(log, log))))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void rejectsALoggedSideThatIsNotBLeftOrRight() {
        SessionDto log = new SessionDto("2026-08-20", "mo",
                Map.of("ex1", Map.of("X", List.of("60"))), List.of(), null, null, null, null);
        StateDto bad = state(List.of(day("mo", exercise("ex1", "Kniebeuge"))), List.of(log));

        assertThatThrownBy(() -> stateService.saveState(userId, bad))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void oneUsersSaveLeavesAnotherUsersStateAlone() {
        User other = new User();
        other.setEmail("other-" + System.nanoTime() + "@example.com");
        other.setPasswordHash("hash");
        other.setCreatedAt(Instant.now());
        userRepository.save(other);

        stateService.saveState(userId, state(List.of(day("mo", exercise("mine", "Kniebeuge"))), List.of()));
        DayDto theirs = new DayDto("di", "DI", customType(other.getId(), "Kraft"), "Plan di",
                List.of(new BlockDto("kraft", null, "Hauptblock", List.of(exercise("theirs", "Rudern")), null)));
        stateService.saveState(other.getId(), state(List.of(theirs), List.of()));

        assertThat(stateService.getState(userId).plan().days()).extracting(DayDto::id).containsExactly("mo");
        assertThat(stateService.getState(other.getId()).plan().days())
                .extracting(DayDto::id).containsExactly("di");
    }

    @Test
    void roundTripsTheRepsOfEachSet() {
        SessionDto log = new SessionDto("2026-08-20", "mo",
                Map.of("ex1", Map.of("B", List.of("60", "62.5", "65"))), List.of(),
                Map.of("ex1", Map.of("B", List.of("8", "", "6"))), null, null, null);
        stateService.saveState(userId, state(List.of(day("mo", exercise("ex1", "Kniebeuge"))), List.of(log)));

        SessionDto loaded = stateService.getState(userId).logs().get(0);
        assertThat(loaded.vals().get("ex1").get("B")).containsExactly("60", "62.5", "65");
        assertThat(loaded.reps().get("ex1").get("B")).containsExactly("8", "", "6");
    }

    @Test
    void leavesRepsOutOfALogThatHasNone() {
        SessionDto log = new SessionDto("2026-08-20", "mo",
                Map.of("ex1", Map.of("B", List.of("60"))), List.of(), Map.of(), null, null, null);
        stateService.saveState(userId, state(List.of(day("mo", exercise("ex1", "Kniebeuge"))), List.of(log)));

        assertThat(stateService.getState(userId).logs().get(0).reps()).isNull();
    }

    @Test
    void refusesARepCountOutsideOneTo999() {
        for (String reps : List.of("0", "1000", "8.5", "acht")) {
            SessionDto log = new SessionDto("2026-08-20", "mo",
                    Map.of("ex1", Map.of("B", List.of("60"))), List.of(),
                    Map.of("ex1", Map.of("B", List.of(reps))), null, null, null);
            StateDto bad = state(List.of(day("mo", exercise("ex1", "Kniebeuge"))), List.of(log));

            assertThatThrownBy(() -> stateService.saveState(userId, bad))
                    .as("reps %s", reps)
                    .isInstanceOf(ResponseStatusException.class)
                    .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                            .isEqualTo(HttpStatus.BAD_REQUEST));
        }
    }

    /**
     * An installed app still running code from before reps sends logs without them. Its save must not
     * erase the counts logged from an up-to-date device — unless it changed the value they belong to.
     */
    @Test
    void keepsStoredRepsWhenAnOlderClientSavesWithoutThem() {
        List<DayDto> plan = List.of(day("mo", exercise("ex1", "Kniebeuge")));
        stateService.saveState(userId, state(plan, List.of(new SessionDto("2026-08-20", "mo",
                Map.of("ex1", Map.of("B", List.of("60", "62.5"))), List.of(),
                Map.of("ex1", Map.of("B", List.of("8", "6"))), null, null, null))));

        // The old client re-sends the first set unchanged and corrects the second.
        stateService.saveState(userId, state(plan, List.of(new SessionDto("2026-08-20", "mo",
                Map.of("ex1", Map.of("B", List.of("60", "65"))), List.of(), null, null, null, null))));

        SessionDto loaded = stateService.getState(userId).logs().get(0);
        assertThat(loaded.reps().get("ex1").get("B")).containsExactly("8", "");
    }

    private static ExerciseDto squat(Integer warmupSets) {
        return new ExerciseDto("ex1", "Kniebeuge", "kg", false, 3, null, null, "5",
                null, null, null, null, null, null, null, warmupSets, null, null);
    }

    private static ExerciseDto rested(Integer restSec) {
        return new ExerciseDto("ex1", "Kniebeuge", "kg", false, 3, null, null, "5",
                null, null, null, null, null, null, null, null, null, restSec);
    }

    @Test
    void roundTripsTheRestAfterEachSet() {
        stateService.saveState(userId, state(List.of(day("mo", rested(90))), List.of()));

        assertThat(stateService.getState(userId).plan().days().get(0).blocks().get(0).ex().get(0).restSec())
                .isEqualTo(90);
    }

    @Test
    void clearsTheRestAnUpToDateClientRemoved() {
        stateService.saveState(userId, state(List.of(day("mo", rested(90))), List.of()));
        stateService.saveState(userId, state(List.of(day("mo", rested(0))), List.of()));

        assertThat(stateService.getState(userId).plan().days().get(0).blocks().get(0).ex().get(0).restSec())
                .isNull();
    }

    @Test
    void keepsTheRestWhenAnOlderClientSavesWithoutIt() {
        stateService.saveState(userId, state(List.of(day("mo", rested(90))), List.of()));
        stateService.saveState(userId, state(List.of(day("mo", rested(null))), List.of()));

        assertThat(stateService.getState(userId).plan().days().get(0).blocks().get(0).ex().get(0).restSec())
                .isEqualTo(90);
    }

    @Test
    void roundTripsWarmupSetsApartFromTheWorkingSets() {
        SessionDto log = new SessionDto("2026-08-20", "mo",
                Map.of("ex1", Map.of("B", List.of("80", "80"))), List.of(),
                Map.of("ex1", Map.of("B", List.of("5", "5"))), null,
                Map.of("ex1", Map.of("B", List.of("40", "60"))),
                Map.of("ex1", Map.of("B", List.of("8", ""))));
        stateService.saveState(userId, state(List.of(day("mo", squat(2))), List.of(log)));

        StateDto loaded = stateService.getState(userId);
        assertThat(loaded.plan().days().get(0).blocks().get(0).ex().get(0).warmupSets()).isEqualTo(2);
        SessionDto loadedLog = loaded.logs().get(0);
        assertThat(loadedLog.vals().get("ex1").get("B")).containsExactly("80", "80");
        assertThat(loadedLog.reps().get("ex1").get("B")).containsExactly("5", "5");
        assertThat(loadedLog.warmupVals().get("ex1").get("B")).containsExactly("40", "60");
        assertThat(loadedLog.warmupReps().get("ex1").get("B")).containsExactly("8", "");
    }

    @Test
    void clearsWarmupSetsAnUpToDateClientRemoved() {
        stateService.saveState(userId, state(List.of(day("mo", squat(2))), List.of(new SessionDto("2026-08-20",
                "mo", Map.of(), List.of(), Map.of(), null, Map.of("ex1", Map.of("B", List.of("40"))), Map.of()))));

        stateService.saveState(userId, state(List.of(day("mo", squat(0))), List.of(new SessionDto("2026-08-20",
                "mo", Map.of(), List.of(), Map.of(), null, Map.of(), Map.of()))));

        StateDto loaded = stateService.getState(userId);
        assertThat(loaded.plan().days().get(0).blocks().get(0).ex().get(0).warmupSets()).isNull();
        assertThat(loaded.logs().get(0).warmupVals()).isNull();
        assertThat(loaded.logs().get(0).warmupReps()).isNull();
    }

    /**
     * As with reps: an installed app running older code must not erase warm-ups it cannot see. Nor
     * may the reps of a warm-up set end up on the working set that shares its number and value.
     */
    @Test
    void keepsWarmupSetsWhenAnOlderClientSavesWithoutThem() {
        stateService.saveState(userId, state(List.of(day("mo", squat(1))), List.of(new SessionDto("2026-08-20",
                "mo", Map.of("ex1", Map.of("B", List.of("60"))), List.of(), Map.of("ex1", Map.of("B", List.of(""))),
                null, Map.of("ex1", Map.of("B", List.of("60"))), Map.of("ex1", Map.of("B", List.of("8")))))));

        stateService.saveState(userId, state(List.of(day("mo", squat(null))), List.of(new SessionDto("2026-08-20",
                "mo", Map.of("ex1", Map.of("B", List.of("60"))), List.of(), null, null, null, null))));

        StateDto loaded = stateService.getState(userId);
        assertThat(loaded.plan().days().get(0).blocks().get(0).ex().get(0).warmupSets()).isEqualTo(1);
        SessionDto loadedLog = loaded.logs().get(0);
        assertThat(loadedLog.reps()).isNull();
        assertThat(loadedLog.warmupVals().get("ex1").get("B")).containsExactly("60");
        assertThat(loadedLog.warmupReps().get("ex1").get("B")).containsExactly("8");
    }

    @Test
    void refusesAWarmupRepCountOutsideOneTo999() {
        SessionDto log = new SessionDto("2026-08-20", "mo", Map.of(), List.of(), Map.of(), null,
                Map.of("ex1", Map.of("B", List.of("40"))), Map.of("ex1", Map.of("B", List.of("0"))));
        StateDto bad = state(List.of(day("mo", squat(1))), List.of(log));

        assertThatThrownBy(() -> stateService.saveState(userId, bad))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    private static ExerciseDto member(String id, String type, int sets, String groupId) {
        return new ExerciseDto(id, id, type, false, sets, null, null, "8",
                null, null, null, null, null, null, null, null, groupId, null);
    }

    private static final List<ExerciseGroupDto> SUPERSET = List.of(new ExerciseGroupDto("g1", 90));

    @Test
    void roundTripsASupersetWithItsRest() {
        stateService.saveState(userId, state(List.of(groupedDay("mo", SUPERSET,
                member("a", "kg", 3, "g1"), member("b", "kg", 3, "g1"), member("c", "kg", 2, null))), List.of()));

        BlockDto block = stateService.getState(userId).plan().days().get(0).blocks().get(0);
        assertThat(block.groups()).containsExactly(new ExerciseGroupDto("g1", 90));
        assertThat(block.ex()).extracting(ExerciseDto::groupId).containsExactly("g1", "g1", null);
    }

    @Test
    void clearsGroupsAnUpToDateClientRemoved() {
        stateService.saveState(userId, state(List.of(groupedDay("mo", SUPERSET,
                member("a", "kg", 3, "g1"), member("b", "kg", 3, "g1"))), List.of()));

        stateService.saveState(userId, state(List.of(groupedDay("mo", List.of(),
                member("a", "kg", 3, null), member("b", "kg", 3, null))), List.of()));

        BlockDto block = stateService.getState(userId).plan().days().get(0).blocks().get(0);
        assertThat(block.groups()).isNull();
        assertThat(block.ex()).extracting(ExerciseDto::groupId).containsOnlyNulls();
    }

    /** As with warm-up sets: an installed app running older code must not erase groups it cannot see. */
    @Test
    void keepsGroupsWhenAnOlderClientSavesWithoutThem() {
        stateService.saveState(userId, state(List.of(groupedDay("mo", SUPERSET,
                member("a", "kg", 3, "g1"), member("b", "kg", 3, "g1"))), List.of()));

        stateService.saveState(userId, state(List.of(day("mo",
                member("a", "kg", 3, null), member("b", "kg", 3, null))), List.of()));

        BlockDto block = stateService.getState(userId).plan().days().get(0).blocks().get(0);
        assertThat(block.groups()).containsExactly(new ExerciseGroupDto("g1", 90));
        assertThat(block.ex()).extracting(ExerciseDto::groupId).containsExactly("g1", "g1");
    }

    /** The older client can't keep a group intact while editing; one it broke is let go, not refused. */
    @Test
    void dropsACarriedGroupAnOlderClientBrokeUp() {
        stateService.saveState(userId, state(List.of(groupedDay("mo", SUPERSET,
                member("a", "kg", 3, "g1"), member("b", "kg", 3, "g1"))), List.of()));

        stateService.saveState(userId, state(List.of(day("mo",
                member("a", "kg", 4, null), member("b", "kg", 3, null))), List.of()));

        BlockDto block = stateService.getState(userId).plan().days().get(0).blocks().get(0);
        assertThat(block.groups()).isNull();
        assertThat(block.ex()).extracting(ExerciseDto::groupId).containsOnlyNulls();
    }

    @Test
    void refusesGroupsTheEditorCouldNotHaveMade() {
        List<StateDto> bad = List.of(
                // unknown group
                state(List.of(groupedDay("mo", List.of(), member("a", "kg", 3, "g1"), member("b", "kg", 3, "g1"))),
                        List.of()),
                // a single member
                state(List.of(groupedDay("mo", SUPERSET, member("a", "kg", 3, "g1"), member("b", "kg", 3, null))),
                        List.of()),
                // members apart
                state(List.of(groupedDay("mo", SUPERSET, member("a", "kg", 3, "g1"), member("b", "kg", 3, null),
                        member("c", "kg", 3, "g1"))), List.of()),
                // unequal sets
                state(List.of(groupedDay("mo", SUPERSET, member("a", "kg", 3, "g1"), member("b", "kg", 4, "g1"))),
                        List.of()),
                // an interval exercise
                state(List.of(groupedDay("mo", SUPERSET, member("a", "kg", 3, "g1"),
                        member("b", "interval", 3, "g1"))), List.of()));

        for (StateDto state : bad) {
            assertThatThrownBy(() -> stateService.saveState(userId, state))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
    }

    private static ExerciseDto intervals(List<ExerciseStepDto> steps, Integer step) {
        return new ExerciseDto("ex1", "Rudern", "kcal", false, 3, null, null, "1",
                "90 s Pause", null, null, null, steps, step, null, null, null, null);
    }

    private static final List<ExerciseStepDto> STEPS = List.of(
            new ExerciseStepDto("W1", 3, "4", null, "15"),
            new ExerciseStepDto("W2", null, "5", "Seil als Kniehebelauf", null),
            new ExerciseStepDto("Taper", 2, null, null, "12.5"));

    @Test
    void roundTripsKcalProgressionStepsAndRatings() {
        SessionDto log = new SessionDto("2026-08-20", "mo",
                Map.of("ex1", Map.of("B", List.of("18", "17"))), List.of(), Map.of(),
                Map.of("ex1", new RatingDto("schwer", "W2")), null, null);
        stateService.saveState(userId, state(List.of(day("mo", intervals(STEPS, 1))), List.of(log)));

        StateDto loaded = stateService.getState(userId);
        ExerciseDto ex = loaded.plan().days().get(0).blocks().get(0).ex().get(0);
        assertThat(ex.type()).isEqualTo("kcal");
        assertThat(ex.steps()).containsExactlyElementsOf(STEPS);
        assertThat(ex.step()).isEqualTo(1);
        assertThat(loaded.logs().get(0).ratings()).containsExactly(Map.entry("ex1", new RatingDto("schwer", "W2")));
    }

    @Test
    void clearsStepsAndRatingsAnUpToDateClientRemoved() {
        List<SessionDto> rated = List.of(new SessionDto("2026-08-20", "mo", Map.of(), List.of(), Map.of(),
                Map.of("ex1", new RatingDto("leicht", "W1")), null, null));
        stateService.saveState(userId, state(List.of(day("mo", intervals(STEPS, 0))), rated));

        stateService.saveState(userId, state(List.of(day("mo", intervals(List.of(), null))),
                List.of(new SessionDto("2026-08-20", "mo", Map.of(), List.of(), Map.of(), Map.of(), null, null))));

        StateDto loaded = stateService.getState(userId);
        ExerciseDto ex = loaded.plan().days().get(0).blocks().get(0).ex().get(0);
        assertThat(ex.steps()).isNull();
        assertThat(ex.step()).isNull();
        assertThat(loaded.logs().get(0).ratings()).isNull();
    }

    /** As with reps: an installed app running older code must not erase what it cannot see. */
    @Test
    void keepsStepsAndRatingsWhenAnOlderClientSavesWithoutThem() {
        stateService.saveState(userId, state(List.of(day("mo", intervals(STEPS, 2))),
                List.of(new SessionDto("2026-08-20", "mo", Map.of(), List.of(), Map.of(),
                        Map.of("ex1", new RatingDto("mittel", "Taper")), null, null))));

        stateService.saveState(userId, state(List.of(day("mo", intervals(null, null))),
                List.of(new SessionDto("2026-08-20", "mo", Map.of(), List.of(), null, null, null, null))));

        StateDto loaded = stateService.getState(userId);
        ExerciseDto ex = loaded.plan().days().get(0).blocks().get(0).ex().get(0);
        assertThat(ex.steps()).containsExactlyElementsOf(STEPS);
        assertThat(ex.step()).isEqualTo(2);
        assertThat(loaded.logs().get(0).ratings()).containsEntry("ex1", new RatingDto("mittel", "Taper"));
    }

    @Test
    void rejectsAStepPastTheLastOne() {
        StateDto bad = state(List.of(day("mo", intervals(STEPS, 3))), List.of());

        assertThatThrownBy(() -> stateService.saveState(userId, bad))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    /**
     * The point of storing images in their own table: the exercise row this reference sat on was
     * deleted and rebuilt by the second save, and the picture is still there.
     */
    @Test
    void keepsThePictureReferenceThroughAPlanEdit() {
        ExerciseImage image = storeImage(userId, Instant.now());

        stateService.saveState(userId, state(
                List.of(day("mo", exercise("ex1", "Sprungkasten", image.getId().toString()))), List.of()));
        stateService.saveState(userId, state(
                List.of(day("mo", exercise("ex1", "Sprungkasten 60cm", image.getId().toString()))), List.of()));

        StateDto loaded = stateService.getState(userId);
        ExerciseDto reloaded = loaded.plan().days().get(0).blocks().get(0).ex().get(0);
        assertThat(reloaded.name()).isEqualTo("Sprungkasten 60cm");
        assertThat(reloaded.imageIds()).containsExactly(image.getId().toString());
        assertThat(exerciseImageRepository.findById(image.getId())).isPresent();
    }

    @Test
    void keepsSeveralPicturesInTheirOrder() {
        String first = storeImage(userId, Instant.now()).getId().toString();
        String second = storeImage(userId, Instant.now()).getId().toString();
        String third = storeImage(userId, Instant.now()).getId().toString();

        stateService.saveState(userId, state(
                List.of(day("mo", exercise("ex1", "Band-Rudern", third, first, second))), List.of()));

        ExerciseDto reloaded = stateService.getState(userId).plan().days().get(0).blocks().get(0).ex().get(0);
        assertThat(reloaded.imageIds()).containsExactly(third, first, second);
        // What a client predating the list reads: the first picture.
        assertThat(reloaded.imageId()).isEqualTo(third);
    }

    /** An installed app still running the old code sends its one picture the old way. */
    @Test
    void acceptsTheSinglePictureOfAnOlderClient() {
        String image = storeImage(userId, Instant.now()).getId().toString();
        ExerciseDto legacy = new ExerciseDto("ex1", "Sprungkasten", "kg", false, 3, null, null, "8",
                null, null, null, image, null, null, null, null, null, null);

        stateService.saveState(userId, state(List.of(day("mo", legacy)), List.of()));

        ExerciseDto reloaded = stateService.getState(userId).plan().days().get(0).blocks().get(0).ex().get(0);
        assertThat(reloaded.imageIds()).containsExactly(image);
    }

    /** Otherwise naming a stranger's id in your own plan would read their photo back out of it. */
    @Test
    void dropsSomeoneElsesPictureFromAPlan() {
        Long other = createOtherUser();
        ExerciseImage theirs = storeImage(other, Instant.now());
        String mine = storeImage(userId, Instant.now()).getId().toString();

        stateService.saveState(userId, state(List.of(day("mo",
                exercise("ex1", "Sprungkasten", theirs.getId().toString(), mine))), List.of()));

        ExerciseDto reloaded = stateService.getState(userId).plan().days().get(0).blocks().get(0).ex().get(0);
        assertThat(reloaded.imageIds()).containsExactly(mine);
        assertThat(exerciseImageRepository.findById(theirs.getId())).isPresent();
    }

    /**
     * A plan edited on the device keeps a new picture's id until it is saved. Swept in the meantime,
     * the id must not refuse the save, or the device would send it again and again.
     */
    @Test
    void savesAPlanWhosePictureWasSweptMeanwhile() {
        String swept = UUID.randomUUID().toString();

        stateService.saveState(userId, state(
                List.of(day("mo", exercise("ex1", "Sprungkasten", swept))), List.of()));

        ExerciseDto reloaded = stateService.getState(userId).plan().days().get(0).blocks().get(0).ex().get(0);
        assertThat(reloaded.name()).isEqualTo("Sprungkasten");
        assertThat(reloaded.imageIds()).isNull();
    }

    @Test
    void sweepsAwayAPictureNoExerciseUsesAnyMore() {
        Instant old = Instant.now().minus(Duration.ofDays(8));
        ExerciseImage kept = storeImage(userId, old);
        ExerciseImage dropped = storeImage(userId, old);
        stateService.saveState(userId, state(List.of(day("mo",
                exercise("ex1", "Sprungkasten", kept.getId().toString()),
                exercise("ex2", "Hürdensprung", dropped.getId().toString()))), List.of()));

        // The picture is taken off ex2 — the shape of pressing "Bild entfernen" and saving.
        stateService.saveState(userId, state(List.of(day("mo",
                exercise("ex1", "Sprungkasten", kept.getId().toString()),
                exercise("ex2", "Hürdensprung"))), List.of()));

        assertThat(exerciseImageRepository.findById(kept.getId())).isPresent();
        assertThat(exerciseImageRepository.findById(dropped.getId())).isEmpty();
    }

    @Test
    void sweepsOnlyThePictureTakenOutOfAList() {
        Instant old = Instant.now().minus(Duration.ofDays(8));
        String kept = storeImage(userId, old).getId().toString();
        String dropped = storeImage(userId, old).getId().toString();
        stateService.saveState(userId, state(
                List.of(day("mo", exercise("ex1", "Sprungkasten", kept, dropped))), List.of()));

        stateService.saveState(userId, state(
                List.of(day("mo", exercise("ex1", "Sprungkasten", kept))), List.of()));

        assertThat(exerciseImageRepository.findById(UUID.fromString(kept))).isPresent();
        assertThat(exerciseImageRepository.findById(UUID.fromString(dropped))).isEmpty();
    }

    /**
     * The upload answers before the plan carrying its id is saved. A save landing in that window
     * would otherwise collect the picture the user is in the middle of attaching.
     */
    @Test
    void sparesAPictureUploadedMomentsAgoThatNothingReferencesYet() {
        ExerciseImage justUploaded = storeImage(userId, Instant.now());

        stateService.saveState(userId, state(List.of(day("mo", exercise("ex1", "Kniebeuge"))), List.of()));

        assertThat(exerciseImageRepository.findById(justUploaded.getId())).isPresent();
    }

    private Long createOtherUser() {
        User other = new User();
        other.setEmail("other-" + UUID.randomUUID() + "@example.com");
        other.setPasswordHash("hash");
        other.setCreatedAt(Instant.now());
        userRepository.save(other);
        return other.getId();
    }

    /** Straight into the repository: what the bytes are does not matter to the plan save. */
    private ExerciseImage storeImage(Long owner, Instant createdAt) {
        ExerciseImage image = new ExerciseImage();
        image.setId(UUID.randomUUID());
        image.setUserId(owner);
        image.setContentType("image/jpeg");
        image.setByteSize(3);
        image.setWidth(40);
        image.setHeight(60);
        image.setData(new byte[] {1, 2, 3});
        image.setCreatedAt(createdAt);
        return exerciseImageRepository.save(image);
    }

    @Test
    void rejectsAPlanFiledUnderSomeoneElsesType() {
        UUID foreignType = customType(createOtherUser(), "Fremd");

        DayDto foreign = new DayDto("mo", "MO", foreignType, "Plan mo", List.of());

        assertThatThrownBy(() -> stateService.saveState(userId, state(List.of(foreign), List.of())))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void keepsATypeAPlanStillBelongsTo() {
        stateService.saveState(userId, state(List.of(day("mo")), List.of()));

        assertThatThrownBy(() -> sessionTypeService.deleteCustomType(userId, typeId))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        stateService.saveState(userId, state(List.of(), List.of()));
        sessionTypeService.deleteCustomType(userId, typeId);
        assertThat(sessionTypeRepository.findByExternalId(typeId)).isEmpty();
    }
}
