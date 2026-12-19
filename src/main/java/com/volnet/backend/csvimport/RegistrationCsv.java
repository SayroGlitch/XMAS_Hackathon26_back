package com.volnet.backend.csvimport;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.constraints.*;

import org.apache.commons.csv.*;
import org.springframework.stereotype.Service;

import java.io.*;
import java.util.*;

@Service
public class RegistrationCsv {
    static final List<String> PEOPLE =
            List.of(
                    "Marca temporală",
                    "Nume complet",
                    "Email",
                    "Telefon",
                    "Vârsta",
                    "Disponibilitate",
                    "Post preferat",
                    "Mărime tricou",
                    "Observații");
    static final List<String> SHIFTS =
            List.of("ID", "Zi", "Început", "Sfârșit", "Post", "Minim", "Maxim");

    public record Entry(int number, List<String> values) {
        String field(int i) {
            return values.get(i).strip();
        }

        String email() {
            return field(2).toLowerCase(Locale.ROOT);
        }

        String phone() {
            String digits = field(3).replaceAll("[ +().-]", "");
            if (!digits.matches("(?:00373|373|0)?[0-9]{8}")) return "";
            return "+373" + digits.substring(digits.length() - 8);
        }
    }

    public record Sheet(boolean shifts, List<Entry> rows, Map<Integer, String> errors) {}

    public Sheet read(String input) {
        var issues = new TreeMap<Integer, String>();
        List<Entry> rows = new ArrayList<>();
        try (var parser =
                CSVParser.parse(
                        input.replaceFirst("^\\uFEFF", ""),
                        CSVFormat.DEFAULT.builder().setHeader().get())) {
            boolean shifts = parser.getHeaderNames().equals(SHIFTS);
            if (!shifts && !parser.getHeaderNames().equals(PEOPLE))
                throw bad("Unexpected CSV headers");
            for (var record : parser) {
                long embeddedLines =
                        record.toList().stream()
                                .mapToLong(
                                        v ->
                                                v.replace("\r\n", "\n")
                                                        .chars()
                                                        .filter(ch -> ch == '\n' || ch == '\r')
                                                        .count())
                                .sum();
                int number = Math.toIntExact(parser.getCurrentLineNumber() - embeddedLines);
                if (record.getRecordNumber() > 5000) throw bad("Limit 5000 rows");
                if (!record.isConsistent()) issues.put(number, "Column count");
                rows.add(new Entry(number, record.toList()));
            }
            return new Sheet(shifts, rows, issues);
        } catch (IOException | UncheckedIOException ex) {
            throw bad("Malformed CSV");
        }
    }

    public List<List<Entry>> groups(List<Entry> rows) {
        Map<String, Integer> contacts = new HashMap<>();
        int[] parent = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            parent[i] = i;
            var row = rows.get(i);
            for (String key : List.of("e:" + row.email(), "p:" + row.phone())) {
                if (key.length() == 2) continue;
                var previous = contacts.putIfAbsent(key, i);
                if (previous != null) parent[root(parent, previous)] = root(parent, i);
            }
        }
        Map<Integer, List<Entry>> groups = new LinkedHashMap<>();
        for (int i = 0; i < rows.size(); i++)
            groups.computeIfAbsent(root(parent, i), k -> new ArrayList<>()).add(rows.get(i));
        return List.copyOf(groups.values());
    }

    private int root(int[] parent, int i) {
        while (i != parent[i]) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }
}
