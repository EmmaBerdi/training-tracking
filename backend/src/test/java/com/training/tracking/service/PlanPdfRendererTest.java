package com.training.tracking.service;

import com.training.tracking.service.PlanPdfRows.ExerciseRow;
import com.training.tracking.service.PlanPdfRows.Section;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The renderer has only the embedded font to draw with; anything it lacks must not break an export. */
class PlanPdfRendererTest {

    private final PlanPdfRenderer renderer = new PlanPdfRenderer();
    private final PlanPdfLayout layout = new PlanPdfLayout();

    @Test
    void umlautsComeOutInTheEmbeddedFontAndNothingElse() throws IOException {
        byte[] pdf = render("Rückenstrecker überkopf", "Grösse ändern");

        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(doc)).contains("Rückenstrecker überkopf", "Grösse ändern");
            assertThat(fontNames(doc)).isNotEmpty().allMatch(name -> name.contains("Inter"));
        }
    }

    @Test
    void charactersTheFontLacksStillRender() throws IOException {
        byte[] pdf = render("Kniebeuge 💪 深蹲", "");

        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(doc)).contains("Kniebeuge");
        }
    }

    private byte[] render(String name, String note) {
        ExerciseRow row = new ExerciseRow("", name, "", "", "", "3 × 8", "", "kg", "", note, "", List.of());
        Section section = new Section("Kraft", "#c6493e", "Hauptteil", List.of(row));
        PlanPdfLayout.Plan plan = new PlanPdfLayout.Plan("Oberkörper", "OK", "Kraft", List.of(section));
        return renderer.render(layout.xhtml(
                new PlanPdfLayout.Document(List.of(plan), List.of(), true, false, "08.12.2026", null)));
    }

    private static List<String> fontNames(PDDocument doc) throws IOException {
        List<String> names = new ArrayList<>();
        for (PDPage page : doc.getPages()) {
            PDResources resources = page.getResources();
            for (COSName font : resources.getFontNames()) {
                names.add(resources.getFont(font).getName());
            }
        }
        return names;
    }
}
