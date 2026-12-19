package com.volnet.backend.csvimport;

import static org.junit.jupiter.api.Assertions.*;

import com.volnet.backend.availability.AvailabilityParserService;

import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.*;

class RegistrationTest {
    @Test
    void originalLines() {
        var sheet =
                new RegistrationCsv()
                        .read(
                                "\uFEFF"
                                        + String.join(",", RegistrationCsv.PEOPLE)
                                        + "\n\n,\"first\nlast\",,,,,,,\n,second,,,,,,,");
        assertEquals(3, sheet.rows().getFirst().number());
        assertEquals(5, sheet.rows().getLast().number());
    }

    final RegistrationCsv csv = new RegistrationCsv();
    final AvailabilityParserService parser = new AvailabilityParserService();

    @Test
    void demos() throws Exception {
        var registrations =
                csv.read(
                        java.nio.file.Files.readString(
                                java.nio.file.Path.of("src/test/resources/voluntari.demo.csv")));
        assertEquals(7, registrations.rows().size());
        assertEquals(5, csv.groups(registrations.rows()).size());
        var shifts =
                csv.read(
                        java.nio.file.Files.readString(
                                java.nio.file.Path.of("src/test/resources/ture.csv")));
        assertEquals(14, shifts.rows().size());
        assertEquals(83, shifts.rows().stream().mapToInt(r -> Integer.parseInt(r.field(5))).sum());
        assertEquals(132, shifts.rows().stream().mapToInt(r -> Integer.parseInt(r.field(6))).sum());
    }

    @Test
    void transitive() {
        var sheet =
                csv.read(
                        "\uFEFF"
                                + String.join(",", RegistrationCsv.PEOPLE)
                                + "\n"
                                + ",,a@x,,,,,,\n"
                                + ",,A@x,060 000 002,,,,,\n"
                                + ",,b@x,+37360000002,,,,,\n"
                                + ",,,,,,,,\n"
                                + ",,,,,,,,");
        assertEquals(3, csv.groups(sheet.rows()).size());
    }

    @Test
    void languages() {
        var start = Instant.parse("2026-12-18T00:00:00Z");
        for (var s :
                List.of(
                        "sat morning",
                        "суббота утро",
                        "sâmbătă 12-16",
                        "Sunday 12:00-18:00",
                        "duminică 20-23",
                        "vineri seara"))
            assertEquals(
                    1, parser.parse(s, start, start.plusSeconds(259200), ZoneOffset.UTC).size(), s);
        for (var s : List.of("depinde", "după ora 14", "nu sat morning", "sun 24-28", ""))
            assertTrue(parser.parse(s, start, start.plusSeconds(259200), ZoneOffset.UTC).isEmpty());
    }
}
