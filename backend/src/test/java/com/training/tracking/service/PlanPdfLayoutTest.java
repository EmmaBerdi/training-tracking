package com.training.tracking.service;

import com.training.tracking.service.PlanPdfRows.ExerciseRow;
import com.training.tracking.service.PlanPdfRows.LogTrack;
import com.training.tracking.service.PlanPdfRows.Section;
import org.junit.jupiter.api.Test;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/** The renderer only takes well-formed XML, and every string in it comes from the user. */
class PlanPdfLayoutTest {

    private final PlanPdfLayout layout = new PlanPdfLayout();

    @Test
    void userTextIsEscapedAndNeverReadAsMarkupOrPlaceholder() {
        String xhtml = layout.xhtml(document(row("<b>Curl</b> & \"Press\" {{plans}}", "Notiz <i>"), true, false));

        assertThat(xhtml).contains("&lt;b&gt;Curl&lt;/b&gt; &amp; &quot;Press&quot; {{plans}}");
        assertThat(xhtml).contains("Notiz &lt;i&gt;");
        assertThat(xhtml).doesNotContain("<b>Curl");
        assertWellFormed(xhtml);
    }

    @Test
    void charactersXmlCannotHoldAreDropped() {
        String xhtml = layout.xhtml(document(row("Bank\u0001drücken￿", ""), false, false));

        assertThat(xhtml).contains("Bankdrücken");
        assertWellFormed(xhtml);
    }

    @Test
    void notesAndLogBoxesOnlyShowWhenAskedFor() {
        ExerciseRow row = row("Kniebeuge", "Tief bleiben");

        String plain = layout.xhtml(document(row, false, false));
        String full = layout.xhtml(document(row, true, true));

        assertThat(plain).doesNotContain("Notiz").doesNotContain("Tief bleiben").doesNotContain("class=\"box\"");
        assertThat(full).contains("Notiz").contains("Tief bleiben");
        assertThat(full.split("class=\"box\"", -1)).hasSize(3 + 1);
        assertWellFormed(full);
    }

    @Test
    void eachBlockShowsItsKindsLabelAndColour() {
        String xhtml = layout.xhtml(document(row("Kniebeuge", ""), false, false));

        assertThat(xhtml).contains("style=\"border-left-color: #c6493e;\"")
                .contains("<span class=\"kind\">· Kraft</span>");
    }

    @Test
    void theLegendListsOnlyTheUnitsUsed() {
        String xhtml = layout.xhtml(document(row("Kniebeuge", ""), false, false));

        assertThat(xhtml).contains("<b>kg</b> Gewicht in Kilogramm").doesNotContain("Kilokalorien");
    }

    private static ExerciseRow row(String name, String note) {
        return new ExerciseRow("", name, "", "", "", "3 × 8", "", "kg", "1:30", note, "",
                List.of(new LogTrack(PlanPdfRows.SIDE_BOTH, 3)));
    }

    private static PlanPdfLayout.Document document(ExerciseRow row, boolean notes, boolean logColumns) {
        Section section = new Section("Kraft", "#c6493e", "Hauptteil", List.of(row));
        PlanPdfLayout.Plan plan = new PlanPdfLayout.Plan("Oberkörper", "OK", "Kraft", List.of(section));
        return new PlanPdfLayout.Document(List.of(plan), List.of(), notes, logColumns, "08.12.2026", null);
    }

    private static void assertWellFormed(String xhtml) {
        assertThatCode(() -> DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new ByteArrayInputStream(xhtml.getBytes(StandardCharsets.UTF_8))))
                .doesNotThrowAnyException();
    }
}
