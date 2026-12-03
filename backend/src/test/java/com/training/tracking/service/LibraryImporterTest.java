package com.training.tracking.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.training.tracking.service.LibraryImporter.FreeExercise;
import com.training.tracking.service.LibraryImporter.Mapped;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class LibraryImporterTest {

    /** The @Size on ExerciseDto.desc: a longer description would make the plan save fail once copied. */
    private static final int PLAN_DESC_MAX = 20000;

    @Test
    void loadedEquipmentLogsAWeight() {
        Mapped squat = LibraryImporter.map(exercise("Barbell Squat", null, "barbell", "strength", "quadriceps"));

        assertThat(squat.type()).isEqualTo("kg");
        assertThat(squat.blockKind()).isEqualTo("kraft");
        assertThat(squat.uni()).isFalse();
    }

    @Test
    void heldPositionsAndStretchesAreTimed() {
        Mapped plank = LibraryImporter.map(exercise("Plank", "static", "body only", "strength", "abdominals"));
        Mapped stretch = LibraryImporter.map(exercise("Calf Stretch", "static", null, "stretching", "calves"));

        assertThat(plank.type()).isEqualTo("sek");
        assertThat(plank.blockKind()).isEqualTo("core");
        assertThat(stretch.type()).isEqualTo("sek");
        assertThat(stretch.blockKind()).isNull();
    }

    @Test
    void categoryAndEquipmentPickTheRest() {
        assertThat(LibraryImporter.map(exercise("Bike", null, "machine", "cardio", "quadriceps")))
                .extracting(Mapped::type, Mapped::blockKind).containsExactly("min", "ausdauer");
        assertThat(LibraryImporter.map(exercise("Band Pull Apart", "pull", "bands", "strength", "shoulders")))
                .extracting(Mapped::type, Mapped::blockKind).containsExactly("band", "kraft");
        assertThat(LibraryImporter.map(exercise("Box Jump", "push", "other", "plyometrics", "hamstrings")))
                .extracting(Mapped::type, Mapped::blockKind).containsExactly("bw", "explosiv");
        assertThat(LibraryImporter.map(exercise("Tire Flip", "push", "other", "strongman", "quadriceps")))
                .extracting(Mapped::type, Mapped::blockKind).containsExactly("kg", "kraft");
    }

    @Test
    void oneArmAndSingleLegExercisesAreLeftRight() {
        assertThat(LibraryImporter.map(exercise("One-Arm Dumbbell Row", "pull", "dumbbell", "strength", "lats")).uni())
                .isTrue();
        assertThat(LibraryImporter.map(exercise("Single Leg Glute Bridge", "push", "body only", "strength", "glutes")).uni())
                .isTrue();
        assertThat(LibraryImporter.map(exercise("Singles Tennis Drill", null, null, "cardio", "quadriceps")).uni())
                .isFalse();
    }

    @Test
    void instructionsBecomeOneLinePerStep() {
        FreeExercise withSteps = new FreeExercise("x", "Push-Up", "push", "body only", "strength",
                List.of("chest"), List.of("Get down.", "Push up."));
        FreeExercise withoutSteps = new FreeExercise("y", "Push-Up", "push", "body only", "strength",
                List.of("chest"), List.of());

        assertThat(LibraryImporter.map(withSteps).description()).isEqualTo("Get down.\nPush up.");
        assertThat(LibraryImporter.map(withoutSteps).description()).isNull();
    }

    /** What changeset 018 and a plan save would refuse, checked against the real file. */
    @Test
    void theSnapshotFitsTheTableAndThePlan() throws Exception {
        List<FreeExercise> snapshot;
        try (InputStream in = new ClassPathResource(LibraryImporter.SNAPSHOT).getInputStream()) {
            snapshot = new ObjectMapper().readValue(in, new TypeReference<>() { });
        }
        assertThat(snapshot).hasSizeGreaterThan(800);

        Set<String> names = new HashSet<>();
        Set<String> ids = new HashSet<>();
        for (FreeExercise exercise : snapshot) {
            Mapped mapped = LibraryImporter.map(exercise);
            assertThat(exercise.id()).isNotBlank().hasSizeLessThanOrEqualTo(128);
            assertThat(ids.add(exercise.id())).as("unique id %s", exercise.id()).isTrue();
            assertThat(mapped.name()).isNotBlank().hasSizeLessThanOrEqualTo(255);
            assertThat(names.add(mapped.name().toLowerCase(Locale.ROOT))).as("unique name %s", mapped.name()).isTrue();
            if (mapped.description() != null) {
                assertThat(mapped.description().length()).isLessThanOrEqualTo(PLAN_DESC_MAX);
            }
        }
    }

    private static FreeExercise exercise(String name, String force, String equipment, String category, String muscle) {
        return new FreeExercise(name.replace(' ', '_'), name, force, equipment, category, List.of(muscle), List.of());
    }
}
