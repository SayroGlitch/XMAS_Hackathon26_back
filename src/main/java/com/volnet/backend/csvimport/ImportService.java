package com.volnet.backend.csvimport;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.application.ParticipationService;
import com.volnet.backend.common.*;
import com.volnet.backend.csvimport.RegistrationCsv.Entry;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.*;
import java.util.*;

@Service
@Transactional
@RequiredArgsConstructor
public class ImportService {
    private final Db db;
    private final com.volnet.backend.membership.Access access;
    private final RegistrationCsv csv;
    private final com.volnet.backend.availability.AvailabilityParserService parser;
    private final ParticipationService participation;
    private final tools.jackson.databind.ObjectMapper json;

    record Summary(
            Long batchId,
            int registrations,
            int uniqueVolunteers,
            int duplicateRows,
            int shifts,
            int minimum,
            int maximum,
            Map<Integer, String> issues) {}

    public Summary preview(long id, MultipartFile file) {
        return process(id, file, false);
    }

    public Summary confirm(long id, MultipartFile file) {
        db.lock();
        return process(id, file, true);
    }

    public Object report(long id) {
        var batch = db.one("select eventId from import_batches where id=?", id);
        access.staff(batch.num("eventId"), true);
        return db.list(
                "select rowNumber,profileId,issue,original from import_records where batchId=?"
                        + " order by rowNumber",
                id);
    }

    Summary process(long event, MultipartFile file, boolean save) {
        var e = access.staff(event, true);
        if (file.isEmpty() || file.getSize() > 2097152) throw bad("CSV must be 1 byte to 2 MiB");
        String content;
        try {
            content =
                    java.nio.charset.StandardCharsets.UTF_8
                            .newDecoder()
                            .decode(java.nio.ByteBuffer.wrap(file.getBytes()))
                            .toString()
                            .replaceFirst("^\\uFEFF", "")
                            .replaceAll("\\r+\\n", "\n");
        } catch (java.io.IOException ex) {
            throw bad("Unreadable UTF-8 CSV");
        }
        var sheet = csv.read(content);
        String digest = com.volnet.backend.auth.AuthService.digest(content);
        var old =
                db.list(
                        "select id from import_batches where eventId=? and digest=?",
                        event,
                        digest);
        Long batch = old.isEmpty() ? null : old.getFirst().id();
        save = save && batch == null;
        if (save)
            batch =
                    db.insert(
                            "insert into import_batches(eventId,digest,createdAt,kind)"
                                    + " values(?,?,?,?)",
                            event,
                            digest,
                            db.now(),
                            sheet.shifts() ? "SHIFTS" : "VOLUNTEERS");
        var issues = sheet.errors();
        var people = new ArrayList<Entry>();
        Map<Integer, Long> links = new HashMap<>();
        int count = 0, min = 0, max = 0;
        Set<String> codes = new HashSet<>();
        if (old.isEmpty())
            for (var s : db.list("select code from shifts where eventId=?", event))
                codes.add(s.str("code").toLowerCase(Locale.ROOT));
        for (var r : sheet.rows()) {
            if (issues.containsKey(r.number())) continue;
            if (sheet.shifts()) {
                var times = parser.parse(r.field(1) + " " + r.field(2) + "-" + r.field(3), e);
                try {
                    int a = Integer.parseInt(r.field(5)), b = Integer.parseInt(r.field(6));
                    if (times.size() != 1
                            || a < 0
                            || b < 1
                            || a > b
                            || b > 100000
                            || r.field(0).isEmpty()
                            || r.field(0).length() > 40
                            || r.field(4).isEmpty()
                            || r.field(4).length() > 120) throw new IllegalArgumentException();
                    var t = times.getFirst();
                    if (t.starts().isBefore(e.time("starts"))
                            || t.ends().isAfter(e.time("ends"))
                            || !codes.add(r.field(0).toLowerCase(Locale.ROOT)))
                        throw new IllegalArgumentException();
                    if (save)
                        db.run(
                                "insert into"
                                    + " shifts(eventId,code,positionName,starts,ends,minimum,maximum)"
                                    + " values(?,?,?,?,?,?,?)",
                                event,
                                r.field(0),
                                r.field(4),
                                t.starts(),
                                t.ends(),
                                a,
                                b);
                    count++;
                    min += a;
                    max += b;
                } catch (IllegalArgumentException ex) {
                    issues.put(r.number(), "Invalid or duplicate shift");
                }
            } else {
                if (r.field(1).length() > 120
                        || r.email().length() > 254
                        || r.field(5).length() > 2000
                        || r.field(6).length() > 120
                        || r.field(7).length() > 32
                        || r.field(8).length() > 2000) {
                    issues.put(r.number(), "Field too long");
                    continue;
                }
                people.add(r);
                if (r.field(1).isEmpty() || r.phone().isEmpty() || r.email().isEmpty())
                    issues.put(r.number(), "Incomplete registration");
                if (parser.parse(r.field(5), e).isEmpty())
                    issues.put(r.number(), "Clarify availability or day outside event");
                if (timestamp(r).equals(LocalDateTime.MIN))
                    issues.put(r.number(), "Invalid timestamp");
            }
        }
        var groups = csv.groups(people);
        Map<String, Long> known = new HashMap<>();
        if (old.isEmpty()) {
            for (var profile :
                    db.list(
                            """
                            select p.id,p.email,p.phone from volunteer_profiles p
                            join applications a on a.profileId=p.id
                            where a.eventId=? and p.memberId is null
                            """,
                            event)) {
                if (!Objects.toString(profile.get("email"), "").isBlank())
                    known.put("e:" + profile.str("email"), profile.id());
                if (!Objects.toString(profile.get("phone"), "").isBlank())
                    known.put("p:" + profile.str("phone"), profile.id());
            }
        }
        for (var group : groups) {
            group.sort(Comparator.comparing(this::timestamp));
            var last = group.getLast();
            String availability = "";
            for (var r : group)
                if (!parser.parse(r.field(5), e).isEmpty()) availability = r.field(5);
            if (group.size() > 1)
                issues.merge(last.number(), "Merged; review history", (a, b) -> a + "; " + b);
            Set<Long> previous = new HashSet<>();
            for (var r : group) {
                if (known.containsKey("e:" + r.email())) previous.add(known.get("e:" + r.email()));
                if (known.containsKey("p:" + r.phone())) previous.add(known.get("p:" + r.phone()));
            }
            if (!previous.isEmpty()) {
                for (var r : group) {
                    issues.put(r.number(), "Matches previous batch; skipped, review manually");
                    if (previous.size() == 1) links.put(r.number(), previous.iterator().next());
                }
                continue;
            }
            if (!save) continue;
            String email = "", phone = "", name = "Volunteer " + last.number();
            for (var r : group) {
                if (!r.email().isBlank()) email = r.email();
                if (!r.phone().isBlank()) phone = r.phone();
                if (!r.field(1).isBlank()) name = r.field(1);
            }
            long profile =
                    db.insert(
                            "insert into"
                                + " volunteer_profiles(orgId,displayName,email,phone,age,shirt,notes)"
                                + " values(?,?,?,?,?,?,?)",
                            e.num("orgId"),
                            name,
                            email,
                            phone,
                            last.field(4).matches("[0-9]{1,3}")
                                    ? Integer.valueOf(last.field(4))
                                    : null,
                            last.field(7),
                            last.field(8));
            participation.enroll(
                    e,
                    profile,
                    new ParticipationService.Availability(availability, last.field(6)),
                    "APPROVED");
            for (var r : group) links.put(r.number(), profile);
        }
        if (save)
            for (var r : sheet.rows())
                db.run(
                        "insert into import_records(batchId,rowNumber,original,issue,profileId)"
                                + " values(?,?,?,?,?)",
                        batch,
                        r.number(),
                        json.writeValueAsString(r.values()),
                        issues.get(r.number()),
                        links.get(r.number()));
        return new Summary(
                batch,
                people.size(),
                groups.size(),
                people.size() - groups.size(),
                count,
                min,
                max,
                issues);
    }

    LocalDateTime timestamp(Entry r) {
        try {
            return LocalDateTime.parse(r.field(0).replace(' ', 'T'));
        } catch (DateTimeException ex) {
            return LocalDateTime.MIN;
        }
    }
}
