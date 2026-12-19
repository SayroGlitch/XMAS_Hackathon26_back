package com.volnet.backend.scheduling;

import static com.volnet.backend.availability.AvailabilityParserService.fold;

import com.volnet.backend.common.Db;

import java.time.Instant;
import java.util.*;

public class Planner {
    public record Pick(long shiftId, long profileId) {}

    public record Coverage(
            long shiftId,
            String code,
            int assigned,
            int minimum,
            int maximum,
            int missing,
            double coveragePercentage) {}

    public record Plan(
            int totalShifts,
            int eligibleVolunteers,
            int assignedVolunteers,
            int totalAssignments,
            int minimumPositions,
            int maximumPositions,
            int missingPositions,
            double coveragePercentage,
            List<String> conflicts,
            List<Long> unassignedVolunteers,
            List<Coverage> coverage,
            List<Pick> assignments) {}

    record Busy(long identity, Instant starts, Instant ends) {}

    private final List<Db.Row> shifts;
    private final Map<Long, Db.Row> people = new TreeMap<>();
    private final Map<Long, List<Long>> candidates = new HashMap<>();
    private final List<Busy> busy = new ArrayList<>();
    private final Set<Pick> existing = new LinkedHashSet<>();
    private final Set<Pick> chosen = new LinkedHashSet<>();
    private final List<String> conflicts = new ArrayList<>();

    public Planner(Db db, long event, boolean regenerate) {
        shifts = db.list("select * from shifts where eventId=? order by ends,starts,code", event);
        var rows =
                db.list(
                        """
                        select p.id,p.displayName,m.userId,a.preference,v.starts,v.ends,t.expiresAt
                        from applications a join volunteer_profiles p on p.id=a.profileId
                        join events e on e.id=a.eventId and e.orgId=p.orgId
                        left join memberships m on m.id=p.memberId left join users u on u.id=m.userId
                        left join trial_accounts t on t.userId=u.id and t.eventId=a.eventId and t.status='APPROVED'
                        left join availabilities v on v.applicationId=a.id
                        where a.eventId=? and p.active=1 and a.status='APPROVED'
                        and (m.id is null or (m.banned=0 and u.enabled=1 and (u.guest=0 or t.expiresAt>?)))
                        order by p.id
                        """,
                        event,
                        db.now());
        for (var r : rows) people.put(r.id(), r);
        for (var s : shifts) {
            candidates.put(
                    s.id(),
                    rows.stream()
                            .filter(
                                    r ->
                                            r.time("starts") != null
                                                    && !r.time("starts").isAfter(s.time("starts"))
                                                    && !r.time("ends").isBefore(s.time("ends"))
                                                    && (r.time("expiresAt") == null
                                                            || !r.time("expiresAt")
                                                                    .isBefore(s.time("ends"))))
                            .map(Db.Row::id)
                            .distinct()
                            .toList());
        }
        for (var a :
                db.list(
                        """
                        select a.shiftId,a.profileId,a.locked,s.eventId,s.starts,s.ends,m.userId,h.id attendanceId
                        from assignments a join shifts s on s.id=a.shiftId join events e on e.id=s.eventId
                        join volunteer_profiles p on p.id=a.profileId left join memberships m on m.id=p.memberId
                        left join attendance h on h.assignmentId=a.id
                        where a.active=1 and (s.eventId=? or (e.status not in ('CANCELLED','ARCHIVED')
                        and exists(select 1 from events x where x.id=? and x.starts<s.ends and x.ends>s.starts)))
                        order by a.id
                        """,
                        event,
                        event)) {
            long profile = a.num("profileId");
            if (a.num("eventId") == event) {
                var pick = new Pick(a.num("shiftId"), profile);
                existing.add(pick);
                if (regenerate && !a.yes("locked") && a.get("attendanceId") == null) continue;
                if (!candidates.get(pick.shiftId).contains(profile))
                    conflicts.add("Review assignment " + pick);
                chosen.add(pick);
            }
            busy.add(
                    new Busy(
                            a.get("userId") == null ? -profile : a.num("userId"),
                            a.time("starts"),
                            a.time("ends")));
        }
    }

    private long identity(long profile) {
        var r = people.get(profile);
        return r.get("userId") == null ? -profile : r.num("userId");
    }

    private long load(long profile) {
        return chosen.stream().filter(p -> p.profileId == profile).count();
    }

    private int count(long shift) {
        return (int) chosen.stream().filter(p -> p.shiftId == shift).count();
    }

    public List<Long> candidates(long shift) {
        var s = shifts.stream().filter(r -> r.id() == shift).findFirst().orElseThrow();
        return candidates.get(shift).stream()
                .filter(
                        p ->
                                busy.stream()
                                        .noneMatch(
                                                b ->
                                                        b.identity == identity(p)
                                                                && b.starts.isBefore(s.time("ends"))
                                                                && b.ends.isAfter(
                                                                        s.time("starts"))))
                .sorted(
                        Comparator.<Long, Boolean>comparing(
                                        p ->
                                                !fold(s.str("positionName"))
                                                        .equals(
                                                                fold(
                                                                        Objects.toString(
                                                                                people.get(p)
                                                                                        .get(
                                                                                                "preference"),
                                                                                ""))))
                                .thenComparingLong(this::load)
                                .thenComparing(p -> !existing.contains(new Pick(shift, p)))
                                .thenComparingLong(p -> p))
                .toList();
    }

    public boolean accepts(long shift, long profile) {
        return shifts.stream().anyMatch(s -> s.id() == shift && count(shift) < s.num("maximum"))
                && candidates(shift).contains(profile);
    }

    private void add(Db.Row s, long profile) {
        chosen.add(new Pick(s.id(), profile));
        busy.add(new Busy(identity(profile), s.time("starts"), s.time("ends")));
    }

    public Plan generate() {
        var order = new ArrayList<>(shifts);
        order.sort(
                Comparator.comparing((Db.Row s) -> s.time("ends"))
                        .thenComparingLong(s -> candidates.get(s.id()).size() - s.num("minimum")));
        // Fill preferences across parallel positions before using flexible candidates.
        for (var end : order.stream().map(s -> s.time("ends")).distinct().toList()) {
            for (boolean preferredOnly : List.of(true, false)) {
                for (var s : order) {
                    if (!end.equals(s.time("ends"))) continue;
                    long needed = s.num("minimum") - count(s.id());
                    if (needed <= 0) continue;
                    for (long p : candidates(s.id())) {
                        if (preferredOnly
                                && !fold(s.str("positionName"))
                                        .equals(
                                                fold(
                                                        Objects.toString(
                                                                people.get(p).get("preference"),
                                                                "")))) continue;
                        add(s, p);
                        if (--needed == 0) break;
                    }
                }
            }
        }
        for (var p : existing)
            if (!chosen.contains(p) && accepts(p.shiftId, p.profileId))
                add(
                        shifts.stream().filter(s -> s.id() == p.shiftId).findFirst().orElseThrow(),
                        p.profileId);
        return summary();
    }

    static double percent(int min, int missing) {
        return min == 0 ? 100 : Math.round(10000.0 * (min - missing) / min) / 100.0;
    }

    public Plan summary() {
        int min = 0, max = 0, missing = 0;
        List<Coverage> coverage = new ArrayList<>();
        for (var s : shifts) {
            int a = (int) s.num("minimum"),
                    b = (int) s.num("maximum"),
                    n = count(s.id()),
                    gap = Math.max(0, a - n);
            coverage.add(new Coverage(s.id(), s.str("code"), n, a, b, gap, percent(a, gap)));
            min += a;
            max += b;
            missing += gap;
        }
        return new Plan(
                shifts.size(),
                people.size(),
                (int) chosen.stream().map(Pick::profileId).distinct().count(),
                chosen.size(),
                min,
                max,
                missing,
                percent(min, missing),
                conflicts,
                people.keySet().stream().filter(p -> load(p) == 0).toList(),
                coverage,
                List.copyOf(chosen));
    }
}
