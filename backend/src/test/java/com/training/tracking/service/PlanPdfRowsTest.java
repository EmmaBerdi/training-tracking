package com.training.tracking.service;

import com.training.tracking.domain.Block;
import com.training.tracking.domain.BlockKind;
import com.training.tracking.domain.Exercise;
import com.training.tracking.domain.ExerciseGroup;
import com.training.tracking.domain.ExerciseStep;
import com.training.tracking.service.PlanPdfRows.ExerciseRow;
import com.training.tracking.service.PlanPdfRows.GroupRow;
import com.training.tracking.service.PlanPdfRows.LogTrack;
import com.training.tracking.service.PlanPdfRows.Section;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The PDF words each kind of exercise the way the app shows it. */
class PlanPdfRowsTest {

    private static final BlockKind KIND = kind("Plyo", "#aa00ff");

    @Test
    void aSectionCarriesItsKindsLabelAndColour() {
        Section section = section(List.of());

        assertThat(section.kindLabel()).isEqualTo("Plyo");
        assertThat(section.kindColor()).isEqualTo("#aa00ff");
        assertThat(section.name()).isEqualTo("Hauptteil");
    }

    @Test
    void aPlainExerciseReadsAsSetsTimesRepsWithItsRest() {
        Exercise ex = exercise("Kniebeuge", "kg");
        ex.setSets(3);
        ex.setReps("8");
        ex.setRestSec((short) 90);

        ExerciseRow row = only(section(List.of(ex)));

        assertThat(row.label()).isEmpty();
        assertThat(row.spec()).isEqualTo("3 × 8");
        assertThat(row.unit()).isEqualTo("kg");
        assertThat(row.rest()).isEqualTo("1:30");
        assertThat(row.log()).containsExactly(new LogTrack(PlanPdfRows.SIDE_BOTH, 3));
    }

    @Test
    void aUnilateralExerciseCountsPerSide() {
        Exercise even = exercise("Ausfallschritt", "kg");
        even.setUni(true);
        even.setSetsL(3);
        even.setSetsR(3);
        even.setReps("10");
        Exercise uneven = exercise("Pistol", "bw");
        uneven.setUni(true);
        uneven.setSetsL(3);
        uneven.setSetsR(2);
        uneven.setReps("5");

        List<PlanPdfRows.Row> rows = section(List.of(even, uneven)).rows();

        ExerciseRow first = (ExerciseRow) rows.get(0);
        assertThat(first.spec()).isEqualTo("3 × 10 je Seite");
        assertThat(first.log()).containsExactly(new LogTrack("L", 3), new LogTrack("R", 3));
        ExerciseRow second = (ExerciseRow) rows.get(1);
        assertThat(second.spec()).isEqualTo("L 3 / R 2 × 5");
        assertThat(second.unit()).isEqualTo("Wdh");
    }

    @Test
    void aSideWithoutSetsIsLeftOut() {
        Exercise ex = exercise("Einbeinig", "kg");
        ex.setUni(true);
        ex.setSetsL(2);
        ex.setSetsR(0);
        ex.setReps("6");

        ExerciseRow row = only(section(List.of(ex)));

        assertThat(row.spec()).isEqualTo("L 2 × 6");
        assertThat(row.log()).containsExactly(new LogTrack("L", 2));
    }

    @Test
    void warmUpSetsAreCountedOnlyForTypesThatRampUp() {
        Exercise ramped = exercise("Bankdrücken", "kg");
        ramped.setSets(3);
        ramped.setReps("5");
        ramped.setWarmupSets((short) 2);
        Exercise single = exercise("Klimmzug", "bw");
        single.setSets(3);
        single.setReps("max");
        single.setWarmupSets((short) 1);
        // Kept from before its type was changed; a time has nothing to ramp.
        Exercise timed = exercise("Plank", "sek");
        timed.setSets(3);
        timed.setReps("");
        timed.setWarmupSets((short) 2);

        List<PlanPdfRows.Row> rows = section(List.of(ramped, single, timed)).rows();

        assertThat(((ExerciseRow) rows.get(0)).specDetail()).isEqualTo("+2 Aufwärmsätze");
        assertThat(((ExerciseRow) rows.get(1)).specDetail()).isEqualTo("+1 Aufwärmsatz");
        assertThat(((ExerciseRow) rows.get(2)).specDetail()).isEmpty();
        assertThat(((ExerciseRow) rows.get(2)).spec()).isEqualTo("3 Sätze");
    }

    @Test
    void groupsAreLetteredInTheirOrderAndRestByTheRound() {
        Exercise alone = exercise("Kreuzheben", "kg");
        alone.setSets(3);
        alone.setReps("5");
        alone.setRestSec((short) 120);
        Exercise a1 = member("Rudern", "g2", 3);
        Exercise a2 = member("Liegestütz", "g2", 3);
        a2.setRestSec((short) 60);
        Exercise b1 = member("Crunch", "g1", 2);
        Exercise b2 = member("Plank", "g1", 2);
        Exercise b3 = member("Russian Twist", "g1", 2);
        Block block = block(new ExerciseGroup("g1", null), new ExerciseGroup("g2", (short) 90));

        List<PlanPdfRows.Row> rows = PlanPdfRows.section(block, KIND, List.of(alone, a1, a2, b1, b2, b3), Map.of())
                .rows();

        assertThat(rows).hasSize(8);
        assertThat(((ExerciseRow) rows.get(0)).rest()).isEqualTo("2:00");
        assertThat(rows.get(1)).isEqualTo(new GroupRow("Supersatz A", "3 Runden · 1:30 Pause"));
        assertThat(((ExerciseRow) rows.get(2)).label()).isEqualTo("A1");
        assertThat(((ExerciseRow) rows.get(3)).label()).isEqualTo("A2");
        assertThat(((ExerciseRow) rows.get(3)).rest()).isEmpty();
        assertThat(rows.get(4)).isEqualTo(new GroupRow("Zirkel B", "2 Runden"));
        assertThat(((ExerciseRow) rows.get(7)).label()).isEqualTo("B3");
    }

    @Test
    void theCurrentStepReplacesThePlansSetsAndRepsAndNamesTheNextOne() {
        Exercise ex = exercise("Klimmzug", "bw");
        ex.setSets(3);
        ex.setReps("5");
        ex.setSteps(List.of(
                new ExerciseStep("Negativ", null, null, null, null),
                new ExerciseStep("Band", 4, "6", "Mit grünem Band", "4 × 6"),
                new ExerciseStep("Frei", null, null, null, null)));
        ex.setCurrentStep(1);

        ExerciseRow row = only(section(List.of(ex)));

        assertThat(row.step()).isEqualTo("Stufe 2/3: Band · Ziel 4 × 6");
        assertThat(row.stepText()).isEqualTo("Mit grünem Band");
        assertThat(row.nextStep()).isEqualTo("Danach: Frei");
        assertThat(row.spec()).isEqualTo("4 × 6");
        assertThat(row.log()).containsExactly(new LogTrack(PlanPdfRows.SIDE_BOTH, 4));
    }

    @Test
    void theLastStepHasNoNextOne() {
        Exercise ex = exercise("Klimmzug", "bw");
        ex.setSets(3);
        ex.setReps("5");
        ex.setSteps(List.of(new ExerciseStep("Frei", null, null, null, null)));
        ex.setCurrentStep(0);

        ExerciseRow row = only(section(List.of(ex)));

        assertThat(row.step()).isEqualTo("Stufe 1/1: Frei");
        assertThat(row.nextStep()).isEmpty();
        assertThat(row.spec()).isEqualTo("3 × 5");
    }

    @Test
    void anIntervalNamesItsTimerAndGetsNoBoxes() {
        Exercise ex = exercise("Tabata", Exercise.TYPE_INTERVAL);
        ex.setSets(4);
        ex.setReps("");
        ex.setTimerId(7L);

        ExerciseRow row = PlanPdfRows.section(block(), KIND, List.of(ex), Map.of(7L, "20/10 × 8")).rows().stream()
                .map(ExerciseRow.class::cast).findFirst().orElseThrow();

        assertThat(row.spec()).isEqualTo("4 Runden");
        assertThat(row.specDetail()).isEqualTo("Timer: 20/10 × 8");
        assertThat(row.unit()).isEqualTo("Intervall");
        assertThat(row.log()).isEmpty();
    }

    private static Section section(List<Exercise> exercises) {
        return PlanPdfRows.section(block(), KIND, exercises, Map.of());
    }

    private static ExerciseRow only(Section section) {
        assertThat(section.rows()).hasSize(1);
        return (ExerciseRow) section.rows().getFirst();
    }

    private static BlockKind kind(String label, String color) {
        BlockKind kind = new BlockKind();
        kind.setLabel(label);
        kind.setColor(color);
        return kind;
    }

    private static Block block(ExerciseGroup... groups) {
        Block block = new Block();
        block.setName("Hauptteil");
        block.setGroups(List.of(groups));
        return block;
    }

    private static Exercise exercise(String name, String type) {
        Exercise ex = new Exercise();
        ex.setName(name);
        ex.setType(type);
        return ex;
    }

    private static Exercise member(String name, String groupKey, int sets) {
        Exercise ex = exercise(name, "kg");
        ex.setSets(sets);
        ex.setReps("10");
        ex.setGroupKey(groupKey);
        return ex;
    }
}
