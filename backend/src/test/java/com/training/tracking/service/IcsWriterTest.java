package com.training.tracking.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Proton Calendar refuses feeds that bend RFC 5545, so the line format is pinned down here. */
class IcsWriterTest {

    @Test
    void textValuesEscapeTheCharactersThatStructureALine() {
        assertThat(IcsWriter.escape("Rücken, locker; dann\\Sauna\nund\r\nDehnen"))
                .isEqualTo("Rücken\\, locker\\; dann\\\\Sauna\\nund\\nDehnen");
    }

    @Test
    void everyLineEndsInCrlf() {
        String ics = new IcsWriter().line("BEGIN", "VCALENDAR").line("END", "VCALENDAR").build();

        assertThat(ics).isEqualTo("BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n");
    }

    @Test
    void aShortLineIsLeftWhole() {
        String line = "S".repeat(75);

        assertThat(IcsWriter.fold(line)).isEqualTo(line);
    }

    @Test
    void longLinesFoldAtSeventyFiveOctetsWithALeadingSpace() {
        String folded = IcsWriter.fold("D".repeat(200));

        for (String part : folded.split("\r\n")) {
            assertThat(part.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75);
        }
        assertThat(folded.split("\r\n")[1]).startsWith(" ");
        assertThat(folded.replace("\r\n ", "")).isEqualTo("D".repeat(200));
    }

    @Test
    void foldingNeverSplitsAMultiByteCharacter() {
        String line = "SUMMARY:" + "ü".repeat(100);

        String folded = IcsWriter.fold(line);

        for (String part : folded.split("\r\n")) {
            byte[] octets = part.getBytes(StandardCharsets.UTF_8);
            assertThat(octets.length).isLessThanOrEqualTo(75);
            assertThat(new String(octets, StandardCharsets.UTF_8)).isEqualTo(part);
        }
        assertThat(folded.replace("\r\n ", "")).isEqualTo(line);
    }

    @Test
    void datesAndMomentsUseTheBasicFormats() {
        String ics = new IcsWriter()
                .date("DTSTART", LocalDate.of(2026, 12, 3))
                .instant("DTSTAMP", Instant.parse("2026-12-03T17:05:09Z"))
                .build();

        assertThat(ics).isEqualTo("DTSTART;VALUE=DATE:20261203\r\nDTSTAMP:20261203T170509Z\r\n");
    }
}
