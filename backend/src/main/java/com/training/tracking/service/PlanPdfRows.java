package com.training.tracking.service;

import com.training.tracking.domain.Block;
import com.training.tracking.domain.Exercise;
import com.training.tracking.domain.ExerciseGroup;
import com.training.tracking.domain.ExerciseStep;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Turns a plan's blocks into the rows the PDF export prints, worded like the app shows them. Pure,
 * so every case of an exercise can be checked without rendering.
 */
public final class PlanPdfRows {

    /** How each exercise type is labelled; mirrors the CHECK on {@code exercise.type} and the client's UNIT. */
    public static final Map<String, String> UNIT = orderedMap(
            "kg", "kg",
            "band", "Band",
            "sek", "Sek",
            "bw", "Wdh",
            "cm", "cm",
            "m", "m",
            "min", "Min",
            "kcal", "kcal",
            Exercise.TYPE_INTERVAL, "Intervall");

    /** What each unit stands for, for the legend at the end. */
    public static final Map<String, String> UNIT_MEANING = Map.of(
            "kg", "Gewicht in Kilogramm",
            "band", "Widerstandsband",
            "sek", "Sekunden",
            "bw", "Wiederholungen mit Körpergewicht",
            "cm", "Zentimeter",
            "m", "Meter",
            "min", "Minuten",
            "kcal", "Kilokalorien",
            Exercise.TYPE_INTERVAL, "läuft mit einem Intervall-Timer");

    /** Block kinds and their labels; mirrors the CHECK on {@code block.kind} and the client's BLOCK_KIND_LABEL. */
    public static final Map<String, String> BLOCK_KIND = orderedMap(
            "huefte", "Hüfte",
            "skill", "Skill",
            "kraft", "Kraft",
            "explosiv", "Explosiv",
            "core", "Core",
            "ausdauer", "Ausdauer");

    /** Types whose working sets may follow warm-up sets; mirrors the client's WITH_WARMUP. */
    private static final Set<String> WITH_WARMUP = Set.of("kg", "band", "bw");

    public static final String SIDE_BOTH = "";
    public static final String SIDE_LEFT = "L";
    public static final String SIDE_RIGHT = "R";

    public record Section(String kind, String name, List<Row> rows) {
    }

    public sealed interface Row permits GroupRow, ExerciseRow {
    }

    /** The head of a superset or circuit: "Supersatz A · 3 Runden · 1:30 Pause". */
    public record GroupRow(String title, String spec) implements Row {
    }

    /**
     * One exercise. {@code label} is "A1" inside a group, else empty; {@code specDetail} is the
     * warm-up sets or the timer an interval runs; {@code step}/{@code nextStep} the progression.
     */
    public record ExerciseRow(String label, String name, String step, String nextStep, String stepText,
                              String spec, String specDetail, String unit, String rest, String note,
                              String description, List<LogTrack> log) implements Row {
    }

    /** The empty boxes one side of an exercise gets for writing its sets down by hand. */
    public record LogTrack(String side, int sets) {
    }

    private PlanPdfRows() {
    }

    /** @param exercises the block's exercises in plan order */
    public static Section section(Block block, List<Exercise> exercises, Map<Long, String> timerNames) {
        Map<String, ExerciseGroup> groups = block.getGroups().stream()
                .collect(Collectors.toMap(ExerciseGroup::getGroupKey, g -> g, (a, b) -> a, LinkedHashMap::new));
        Map<String, List<Exercise>> members = new LinkedHashMap<>();
        for (Exercise ex : exercises) {
            if (ex.getGroupKey() != null && groups.containsKey(ex.getGroupKey())) {
                members.computeIfAbsent(ex.getGroupKey(), k -> new ArrayList<>()).add(ex);
            }
        }
        // Lettered in the order the groups first show up, as the app lists them.
        Map<String, Character> letters = new LinkedHashMap<>();
        members.keySet().forEach(key -> letters.put(key, (char) ('A' + letters.size())));

        List<Row> rows = new ArrayList<>();
        Map<String, Integer> numbered = new LinkedHashMap<>();
        for (Exercise ex : exercises) {
            Character letter = ex.getGroupKey() == null ? null : letters.get(ex.getGroupKey());
            if (letter == null) {
                rows.add(exercise(ex, "", restClock(ex.getRestSec()), timerNames));
                continue;
            }
            int n = numbered.merge(ex.getGroupKey(), 1, Integer::sum);
            if (n == 1) {
                rows.add(groupHead(letter, members.get(ex.getGroupKey()), groups.get(ex.getGroupKey())));
            }
            // A member rests by its group, after the round, not after its own sets.
            rows.add(exercise(ex, letter + String.valueOf(n), "", timerNames));
        }
        return new Section(block.getKind(), block.getName(), rows);
    }

    static GroupRow groupHead(char letter, List<Exercise> members, ExerciseGroup group) {
        String title = (members.size() == 2 ? "Supersatz " : "Zirkel ") + letter;
        int rounds = members.stream()
                .flatMap(ex -> tracks(ex).stream())
                .mapToInt(LogTrack::sets)
                .max().orElse(0);
        String rest = group.getRestSec() == null ? "" : restClock(group.getRestSec());
        String spec = rounds + " Runden" + (rest.isEmpty() ? "" : " · " + rest + " Pause");
        return new GroupRow(title, spec);
    }

    static ExerciseRow exercise(Exercise ex, String label, String rest, Map<Long, String> timerNames) {
        List<ExerciseStep> steps = ex.getSteps();
        int at = stepIndex(ex);
        ExerciseStep current = currentStep(ex);
        ExerciseStep next = at + 1 < steps.size() ? steps.get(at + 1) : null;

        String step = "";
        String stepText = "";
        if (current != null) {
            step = "Stufe " + (at + 1) + "/" + steps.size() + ": " + current.getName()
                    + (hasText(current.getTarget()) ? " · Ziel " + current.getTarget() : "");
            stepText = nullToEmpty(current.getText());
        }
        String nextStep = next == null ? "" : "Danach: " + next.getName();

        boolean interval = Exercise.TYPE_INTERVAL.equals(ex.getType());
        String spec;
        String specDetail;
        if (interval) {
            spec = intervalRounds(ex, current) + " Runden";
            String timer = ex.getTimerId() == null ? null : timerNames.get(ex.getTimerId());
            specDetail = timer == null ? "" : "Timer: " + timer;
        } else {
            spec = spec(ex, current);
            int warmups = WITH_WARMUP.contains(ex.getType()) ? ex.getWarmupSets() : 0;
            specDetail = warmups == 0 ? "" : "+" + warmups + (warmups == 1 ? " Aufwärmsatz" : " Aufwärmsätze");
        }
        return new ExerciseRow(label, ex.getName(), step, nextStep, stepText, spec, specDetail,
                UNIT.getOrDefault(ex.getType(), ex.getType()), rest, nullToEmpty(ex.getNote()),
                nullToEmpty(ex.getDescription()), interval ? List.of() : tracks(ex));
    }

    /**
     * The sides an exercise is logged on with their set counts, as the client's exerciseTracks: a
     * side without sets is left out, and the current step's set count replaces the plan's.
     */
    static List<LogTrack> tracks(Exercise ex) {
        if (Exercise.TYPE_INTERVAL.equals(ex.getType())) {
            return List.of();
        }
        Integer stepSets = currentStep(ex) == null ? null : currentStep(ex).getSets();
        if (!ex.isUni()) {
            int sets = stepSets != null ? stepSets : orZero(ex.getSets());
            return sets > 0 ? List.of(new LogTrack(SIDE_BOTH, sets)) : List.of();
        }
        List<LogTrack> tracks = new ArrayList<>();
        if (orZero(ex.getSetsL()) > 0) {
            tracks.add(new LogTrack(SIDE_LEFT, stepSets != null ? stepSets : ex.getSetsL()));
        }
        if (orZero(ex.getSetsR()) > 0) {
            tracks.add(new LogTrack(SIDE_RIGHT, stepSets != null ? stepSets : ex.getSetsR()));
        }
        return tracks;
    }

    /** "3 × 8", "3 × 8 je Seite", "L 3 / R 2 × 8"; just the sets when the plan names no reps. */
    private static String spec(Exercise ex, ExerciseStep current) {
        String reps = current != null && hasText(current.getReps()) ? current.getReps() : nullToEmpty(ex.getReps());
        List<LogTrack> tracks = tracks(ex);
        String sets;
        String perSide = "";
        if (tracks.isEmpty()) {
            sets = "0";
        } else if (!ex.isUni()) {
            sets = String.valueOf(tracks.getFirst().sets());
        } else if (tracks.size() == 2 && tracks.get(0).sets() == tracks.get(1).sets()) {
            sets = String.valueOf(tracks.getFirst().sets());
            perSide = " je Seite";
        } else {
            sets = tracks.stream().map(t -> t.side() + " " + t.sets()).collect(Collectors.joining(" / "));
        }
        if (reps.isBlank()) {
            return sets + " Sätze" + perSide;
        }
        return sets + " × " + reps.strip() + perSide;
    }

    /** As the client's intervalRounds: the current step's set count, else the plan's larger side. */
    private static int intervalRounds(Exercise ex, ExerciseStep current) {
        if (current != null && current.getSets() != null) {
            return current.getSets();
        }
        return ex.isUni() ? Math.max(orZero(ex.getSetsL()), orZero(ex.getSetsR())) : orZero(ex.getSets());
    }

    private static int stepIndex(Exercise ex) {
        return ex.getCurrentStep() == null ? 0 : ex.getCurrentStep();
    }

    private static ExerciseStep currentStep(Exercise ex) {
        int at = stepIndex(ex);
        return at < ex.getSteps().size() ? ex.getSteps().get(at) : null;
    }

    /** "1:30", as the app's clock shows a rest; empty for none. */
    static String restClock(int seconds) {
        return seconds <= 0 ? "" : seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }

    private static int orZero(Integer value) {
        return value == null ? 0 : value;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static Map<String, String> orderedMap(String... keysAndValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return Collections.unmodifiableMap(map);
    }
}
