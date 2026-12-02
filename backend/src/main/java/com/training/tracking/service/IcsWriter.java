package com.training.tracking.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Writes iCalendar (RFC 5545) content lines. Kept to the strict form on purpose: Proton Calendar
 * rejects a feed that Google or Apple would quietly accept, so every line ends in CRLF, is folded at
 * 75 octets and has its text values escaped.
 */
final class IcsWriter {

    private static final int MAX_LINE_OCTETS = 75;
    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter UTC_DATE_TIME =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

    private final StringBuilder out = new StringBuilder();

    /** A property whose value is written as is: dates, codes, URIs. */
    IcsWriter line(String name, String value) {
        out.append(fold(name + ":" + value)).append("\r\n");
        return this;
    }

    /** A TEXT property, escaped. */
    IcsWriter text(String name, String value) {
        return line(name, escape(value));
    }

    /** An all-day date, e.g. {@code DTSTART;VALUE=DATE:20261203}. */
    IcsWriter date(String name, LocalDate date) {
        return line(name + ";VALUE=DATE", DATE.format(date));
    }

    /**
     * A moment in UTC, e.g. {@code DTSTART:20261203T170000Z}. UTC rather than a TZID, which would
     * need a VTIMEZONE block of its own; every calendar shows it in the viewer's zone.
     */
    IcsWriter instant(String name, Instant instant) {
        return line(name, UTC_DATE_TIME.format(instant));
    }

    String build() {
        return out.toString();
    }

    static String escape(String value) {
        return value
                .replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace(",", "\\,")
                .replace("\r\n", "\\n")
                .replace("\r", "\\n")
                .replace("\n", "\\n");
    }

    /**
     * Breaks a line into chunks of at most 75 octets, each continuation starting with a space.
     * Splits only between code points, so a multi-byte character like an umlaut stays whole.
     */
    static String fold(String line) {
        StringBuilder folded = new StringBuilder(line.length() + 8);
        int octets = 0;
        for (int i = 0; i < line.length(); ) {
            int codePoint = line.codePointAt(i);
            String character = new String(Character.toChars(codePoint));
            int size = character.getBytes(StandardCharsets.UTF_8).length;
            if (octets + size > MAX_LINE_OCTETS) {
                folded.append("\r\n ");
                octets = 1;
            }
            folded.append(character);
            octets += size;
            i += Character.charCount(codePoint);
        }
        return folded.toString();
    }
}
