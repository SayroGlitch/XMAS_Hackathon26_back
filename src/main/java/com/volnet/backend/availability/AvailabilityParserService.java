package com.volnet.backend.availability;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AvailabilityParserService {
    public record Window(Instant starts, Instant ends) {}

    private static final Pattern RANGE =
            Pattern.compile("(\\d{1,2})(?::(\\d{2}))?\\s*[-–—]\\s*(\\d{1,2})(?::(\\d{2}))?");

    public static String fold(String s) {
        return Normalizer.normalize(s.strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
    }

    static DayOfWeek day(String s) {
        return switch (s) {
            case "luni", "monday", "mon", "понедельник" -> DayOfWeek.MONDAY;
            case "marti", "tuesday", "tue", "вторник" -> DayOfWeek.TUESDAY;
            case "miercuri", "wednesday", "wed", "среда" -> DayOfWeek.WEDNESDAY;
            case "joi", "thursday", "thu", "четверг" -> DayOfWeek.THURSDAY;
            case "vineri", "friday", "fri", "пятница" -> DayOfWeek.FRIDAY;
            case "sambata", "saturday", "sat", "суббота" -> DayOfWeek.SATURDAY;
            case "duminica", "sunday", "sun", "воскресенье" -> DayOfWeek.SUNDAY;
            default -> throw new IllegalArgumentException();
        };
    }

    public List<Window> parse(String text, Instant start, Instant end, ZoneId zone) {
        if (text == null) return List.of();
        var result = new ArrayList<Window>();
        try {
            for (String item : fold(text).split("[;,\\n]+")) {
                String[] parts = item.strip().split("\\s+", 2);
                if (parts.length != 2) return List.of();
                var date =
                        start.atZone(zone)
                                .toLocalDate()
                                .with(TemporalAdjusters.nextOrSame(day(parts[0])));
                String range =
                        switch (parts[1]) {
                            case "morning", "dimineata", "утро" -> "8-12";
                            case "afternoon", "dupa-amiaza", "день" -> "12-16";
                            case "evening", "seara", "вечер" -> "18-22";
                            default -> parts[1];
                        };
                var m = RANGE.matcher(range);
                if (!m.matches()) return List.of();
                var a = date.atTime(hour(m, 1)).atZone(zone).toInstant();
                var b = date.atTime(hour(m, 3)).atZone(zone).toInstant();
                if (!a.isBefore(b)) return List.of();
                if (a.isBefore(end) && b.isAfter(start)) result.add(new Window(a, b));
            }
        } catch (DateTimeException | IllegalArgumentException ex) {
            return List.of();
        }
        return result;
    }

    private LocalTime hour(Matcher m, int i) {
        return LocalTime.of(
                Integer.parseInt(m.group(i)),
                m.group(i + 1) == null ? 0 : Integer.parseInt(m.group(i + 1)));
    }

    public List<Window> parse(String text, Db.Row e) {
        return parse(text, e.time("starts"), e.time("ends"), ZoneId.of(e.str("zone")));
    }
}
