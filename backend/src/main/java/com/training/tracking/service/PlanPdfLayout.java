package com.training.tracking.service;

import com.training.tracking.service.PlanPdfRows.ExerciseRow;
import com.training.tracking.service.PlanPdfRows.GroupRow;
import com.training.tracking.service.PlanPdfRows.LogTrack;
import com.training.tracking.service.PlanPdfRows.Row;
import com.training.tracking.service.PlanPdfRows.Section;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static com.training.tracking.service.Templates.fill;
import static com.training.tracking.service.Templates.load;

/**
 * Writes the plan export as XHTML (from {@code pdf/plans.html}) for the PDF renderer, which needs
 * well-formed XML: every tag closed and every user string escaped.
 */
@Component
public class PlanPdfLayout {

    /** The block-kind colours of the app's stylesheet (global.scss). */
    private static final Map<String, String> KIND_COLOR = Map.of(
            "huefte", "#f2c14e",
            "skill", "#5b9bc9",
            "kraft", "#c6493e",
            "explosiv", "#4e9e6a",
            "core", "#8a8a94",
            "ausdauer", "#c08040");

    /** Characters XML 1.0 can't hold at all, not even escaped; one in a note would fail the whole export. */
    private static final Pattern NOT_XML = Pattern.compile("[^\\x09\\x0A\\x0D\\x20-\\uD7FF\\uE000-\\uFFFD\\x{10000}-\\x{10FFFF}]");

    public record Plan(String title, String shortLabel, String typeLabel, List<Section> sections) {
    }

    /**
     * @param warmup     the warm-up list printed on every plan; empty to leave it out
     * @param notes      whether notes, descriptions and step texts are printed
     * @param logColumns whether every exercise gets empty boxes to log its sets by hand
     * @param userName   the account's display name; null to leave it out
     */
    public record Document(List<Plan> plans, List<String> warmup, boolean notes, boolean logColumns,
                           String date, String userName) {
    }

    private final String template = load("pdf/plans.html");

    public String xhtml(Document doc) {
        StringBuilder plans = new StringBuilder();
        Set<String> units = new LinkedHashSet<>();
        for (int i = 0; i < doc.plans().size(); i++) {
            plan(plans, doc.plans().get(i), i == 0, doc, units);
        }
        return fill(template, Map.of(
                "date", escape(doc.date()),
                "plans", plans.toString(),
                "legend", legend(units)));
    }

    private static void plan(StringBuilder out, Plan plan, boolean first, Document doc, Set<String> units) {
        out.append("<div class=\"plan").append(first ? " first" : "").append("\">\n");
        out.append("<h1>").append(escape(plan.title())).append("</h1>\n");
        List<String> meta = new ArrayList<>(List.of(plan.shortLabel(), plan.typeLabel(), "Stand " + doc.date()));
        if (doc.userName() != null && !doc.userName().isBlank()) {
            meta.add(doc.userName());
        }
        out.append("<div class=\"meta\">").append(escape(String.join(" · ", meta))).append("</div>\n");

        if (!doc.warmup().isEmpty()) {
            out.append("<div class=\"warmup\"><h2>Aufwärmen</h2><ul>\n");
            for (String item : doc.warmup()) {
                out.append("<li><span class=\"check\"></span>").append(escape(item)).append("</li>\n");
            }
            out.append("</ul></div>\n");
        }

        for (Section section : plan.sections()) {
            section(out, section, doc, units);
        }
        out.append("</div>\n");
    }

    private static void section(StringBuilder out, Section section, Document doc, Set<String> units) {
        String color = KIND_COLOR.getOrDefault(section.kind(), "#8a8a94");
        String kind = PlanPdfRows.BLOCK_KIND.getOrDefault(section.kind(), section.kind());
        out.append("<div class=\"block\" style=\"border-left-color: ").append(color).append(";\">\n");
        out.append("<h2>").append(escape(section.name()))
                .append(" <span class=\"kind\">· ").append(escape(kind)).append("</span></h2>\n");
        if (section.rows().isEmpty()) {
            out.append("</div>\n");
            return;
        }
        int columns = doc.notes() ? 6 : 5;
        out.append("<table><thead><tr><th class=\"label\"></th><th>Übung</th><th class=\"spec\">Sätze × Wdh.</th>")
                .append("<th class=\"unit\">Einheit</th><th class=\"rest\">Pause</th>")
                .append(doc.notes() ? "<th class=\"note\">Notiz</th>" : "")
                .append("</tr></thead><tbody>\n");
        for (Row row : section.rows()) {
            switch (row) {
                case GroupRow group -> out.append("<tr class=\"group\"><td colspan=\"").append(columns).append("\">")
                        .append(escape(group.title()))
                        .append(" <span class=\"group-spec\">· ").append(escape(group.spec())).append("</span>")
                        .append("</td></tr>\n");
                case ExerciseRow ex -> {
                    units.add(ex.unit());
                    exercise(out, ex, doc, columns);
                }
            }
        }
        out.append("</tbody></table>\n</div>\n");
    }

    private static void exercise(StringBuilder out, ExerciseRow ex, Document doc, int columns) {
        boolean descriptionRow = doc.notes() && !ex.description().isBlank();
        boolean logRow = doc.logColumns() && !ex.log().isEmpty();
        out.append(descriptionRow || logRow ? "<tr class=\"cont\">" : "<tr>");
        out.append("<td class=\"label\">").append(escape(ex.label())).append("</td>");

        out.append("<td>").append(escape(ex.name()));
        smallLine(out, ex.step());
        if (doc.notes()) {
            smallLine(out, ex.stepText());
        }
        smallLine(out, ex.nextStep());
        out.append("</td>");

        out.append("<td class=\"spec\">").append(escape(ex.spec()));
        smallLine(out, ex.specDetail());
        out.append("</td>");
        out.append("<td class=\"unit\">").append(escape(ex.unit())).append("</td>");
        out.append("<td class=\"rest\">").append(escape(ex.rest())).append("</td>");
        if (doc.notes()) {
            out.append("<td class=\"note text\">").append(escape(ex.note())).append("</td>");
        }
        out.append("</tr>\n");

        if (descriptionRow) {
            out.append(logRow ? "<tr class=\"cont\">" : "<tr>")
                    .append("<td></td><td class=\"small text\" colspan=\"").append(columns - 1).append("\">")
                    .append(escape(ex.description())).append("</td></tr>\n");
        }
        if (logRow) {
            out.append("<tr><td></td><td colspan=\"").append(columns - 1).append("\">");
            for (LogTrack track : ex.log()) {
                out.append("<div>");
                if (!track.side().isEmpty()) {
                    out.append("<span class=\"side\">").append(escape(track.side())).append("</span>");
                }
                out.append("<span class=\"box\"></span>".repeat(track.sets())).append("</div>");
            }
            out.append("</td></tr>\n");
        }
    }

    private static void smallLine(StringBuilder out, String text) {
        if (!text.isBlank()) {
            out.append("<div class=\"small text\">").append(escape(text)).append("</div>");
        }
    }

    /** Only the units this export uses, in the app's order. */
    private static String legend(Set<String> used) {
        StringBuilder out = new StringBuilder();
        PlanPdfRows.UNIT.forEach((type, unit) -> {
            if (used.contains(unit)) {
                out.append(out.isEmpty() ? "" : " · ")
                        .append("<b>").append(escape(unit)).append("</b> ")
                        .append(escape(PlanPdfRows.UNIT_MEANING.get(type)));
            }
        });
        return out.isEmpty() ? "" : "<div class=\"legend\">Einheiten: " + out + "</div>";
    }

    static String escape(String value) {
        return HtmlUtils.htmlEscape(NOT_XML.matcher(value).replaceAll(""), StandardCharsets.UTF_8.name());
    }
}
