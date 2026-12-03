package com.training.tracking.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.training.tracking.domain.LibraryExercise;
import com.training.tracking.repository.LibraryExerciseRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Brings the built-in library in line with the free-exercise-db snapshot on every start: new entries
 * are inserted, changed ones updated, and ones the snapshot dropped deleted. Plans hold copies, so
 * none of that reaches anyone's plan. See {@code resources/library/free-exercise-db/README.md}.
 */
@Component
public class LibraryImporter implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LibraryImporter.class);

    static final String SNAPSHOT = "library/free-exercise-db/exercises.json";

    // The values of exercise.type and block.kind the mapping produces; see changeset 018.
    private static final String TYPE_KG = "kg";
    private static final String TYPE_BAND = "band";
    private static final String TYPE_SEK = "sek";
    private static final String TYPE_BW = "bw";
    private static final String TYPE_MIN = "min";
    private static final String KIND_KRAFT = "kraft";
    private static final String KIND_EXPLOSIV = "explosiv";
    private static final String KIND_CORE = "core";
    private static final String KIND_AUSDAUER = "ausdauer";

    /** Equipment that adds a load, so the weight is what gets logged. */
    private static final Set<String> LOADED = Set.of(
            "barbell", "dumbbell", "cable", "e-z curl bar", "kettlebells", "machine", "medicine ball");

    /** "One-Arm Row", "Single Leg Deadlift": trained one side at a time. */
    private static final Pattern ONE_SIDED = Pattern.compile("\\b(one|single)[- ](arm|leg)\\b",
            Pattern.CASE_INSENSITIVE);

    /** One entry of the snapshot, with the fields the mapping reads. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record FreeExercise(String id, String name, String force, String equipment, String category,
                        List<String> primaryMuscles, List<String> instructions) {
    }

    /** What a library row gets from one snapshot entry. */
    record Mapped(String name, String type, boolean uni, String blockKind, String description) {
    }

    private final LibraryExerciseRepository repository;
    private final ExerciseImageService exerciseImageService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public LibraryImporter(LibraryExerciseRepository repository,
                           ExerciseImageService exerciseImageService,
                           ObjectMapper objectMapper,
                           TransactionTemplate transactionTemplate) {
        this.repository = repository;
        this.exerciseImageService = exerciseImageService;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
    }

    /** A failed import leaves the previous library in place rather than keeping the app from starting. */
    @Override
    public void run(ApplicationArguments args) {
        try {
            List<FreeExercise> snapshot = readSnapshot();
            transactionTemplate.executeWithoutResult(status -> sync(snapshot));
        } catch (RuntimeException e) {
            log.error("Exercise library import failed; the library stays as it was", e);
        }
    }

    private List<FreeExercise> readSnapshot() {
        try (InputStream in = new ClassPathResource(SNAPSHOT).getInputStream()) {
            return objectMapper.readValue(in, new TypeReference<>() { });
        } catch (IOException e) {
            throw new UncheckedIOException("could not read " + SNAPSHOT, e);
        }
    }

    private void sync(List<FreeExercise> snapshot) {
        Map<String, LibraryExercise> existing = repository.findAllBySource(LibraryExercise.SOURCE_FREE_EXERCISE_DB)
                .stream()
                .collect(Collectors.toMap(LibraryExercise::getSourceRef, Function.identity()));
        Set<String> kept = snapshot.stream().map(FreeExercise::id).collect(Collectors.toSet());

        // Dropped ones go first, so an entry the dataset re-filed under a new id can take its name over.
        List<LibraryExercise> dropped = existing.values().stream()
                .filter(row -> !kept.contains(row.getSourceRef()))
                .toList();
        repository.deleteAll(dropped);
        repository.flush();
        // The photos admins gave a dropped entry; plans that copied them keep their copies.
        exerciseImageService.collectLibraryOrphans();

        Instant now = Instant.now();
        int inserted = 0;
        int updated = 0;
        for (FreeExercise exercise : snapshot) {
            Mapped mapped = map(exercise);
            LibraryExercise row = existing.get(exercise.id());
            if (row == null) {
                row = new LibraryExercise();
                row.setSource(LibraryExercise.SOURCE_FREE_EXERCISE_DB);
                row.setSourceRef(exercise.id());
                row.setCreatedAt(now);
                inserted++;
            } else if (mapped.equals(current(row))) {
                continue;
            } else {
                updated++;
            }
            row.setName(mapped.name());
            row.setType(mapped.type());
            row.setUni(mapped.uni());
            row.setBlockKind(mapped.blockKind());
            row.setDescription(mapped.description());
            row.setUpdatedAt(now);
            repository.save(row);
        }
        if (inserted + updated + dropped.size() > 0) {
            log.info("Exercise library: {} added, {} updated, {} removed", inserted, updated, dropped.size());
        }
    }

    /**
     * The dataset has no sets or reps, so those stay empty and the plan's defaults apply. Its fields
     * describe the movement rather than how it's logged, so type and block kind are a best guess the
     * user corrects in the plan.
     */
    static Mapped map(FreeExercise exercise) {
        List<String> instructions = exercise.instructions() == null ? List.of() : exercise.instructions();
        return new Mapped(
                exercise.name().strip(),
                type(exercise),
                ONE_SIDED.matcher(exercise.name()).find(),
                blockKind(exercise),
                instructions.isEmpty() ? null : String.join("\n", instructions));
    }

    private static String type(FreeExercise exercise) {
        // Held positions (plank, side bridge) are timed like stretches.
        if ("stretching".equals(exercise.category()) || "static".equals(exercise.force())) {
            return TYPE_SEK;
        }
        if ("cardio".equals(exercise.category())) {
            return TYPE_MIN;
        }
        if ("bands".equals(exercise.equipment())) {
            return TYPE_BAND;
        }
        // Strongman lists its implements (stones, logs, sleds) as "other", but they are all loads.
        if ("strongman".equals(exercise.category())
                || (exercise.equipment() != null && LOADED.contains(exercise.equipment()))) {
            return TYPE_KG;
        }
        return TYPE_BW;
    }

    /** No block kind fits stretching, so it stays open. */
    private static String blockKind(FreeExercise exercise) {
        return switch (exercise.category() == null ? "" : exercise.category()) {
            case "plyometrics", "olympic weightlifting" -> KIND_EXPLOSIV;
            case "cardio" -> KIND_AUSDAUER;
            case "stretching" -> null;
            default -> exercise.primaryMuscles() != null && exercise.primaryMuscles().contains("abdominals")
                    ? KIND_CORE
                    : KIND_KRAFT;
        };
    }

    private static Mapped current(LibraryExercise row) {
        return new Mapped(row.getName(), row.getType(), row.isUni(), row.getBlockKind(), row.getDescription());
    }
}
