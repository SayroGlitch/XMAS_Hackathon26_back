package com.volnet.backend.attendance;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.constraints.*;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@Transactional
@RequiredArgsConstructor
public class AttendanceService {
    private final Db db;
    private final com.volnet.backend.membership.Access access;

    enum Status {
        PRESENT,
        LATE,
        ABSENT
    }

    record Correction(@NotNull Status status, Instant checkIn, Instant checkOut) {}

    record PublicShift(
            String shiftId,
            List<String> displayNames,
            int assigned,
            int minimum,
            int maximum,
            int missing,
            long workedMinutes) {}

    record Rating(@Min(1) @Max(5) int score) {}

    record Feedback(@Min(1) @Max(5) int score, @Size(max = 2000) String comments) {}

    public static long minutes(Instant start, Instant end, Instant in, Instant out) {
        if (in == null || out == null) return 0;
        return Math.max(
                0,
                Duration.between(in.isAfter(start) ? in : start, out.isBefore(end) ? out : end)
                        .toMinutes());
    }

    public Object arrive(long id, Instant at) {
        db.lock();
        var a = access.assignment(id);
        require(
                !db.exists("select id from attendance where assignmentId=?", id),
                "Already recorded");
        Instant in = at == null ? db.now() : at;
        return correct(
                id,
                new Correction(
                        in.isAfter(a.time("starts")) ? Status.LATE : Status.PRESENT, in, null));
    }

    public Object leave(long id, Instant at) {
        db.lock();
        access.assignment(id);
        var row = db.one("select * from attendance where assignmentId=?", id);
        if (row.time("checkOut") != null) return row;
        require(row.time("checkIn") != null, "No arrival");
        return correct(
                id,
                new Correction(
                        Status.valueOf(row.str("status")),
                        row.time("checkIn"),
                        at == null ? db.now() : at));
    }

    public Object correct(long id, Correction b) {
        db.lock();
        var a = access.assignment(id);
        boolean absent = b.status == Status.ABSENT;
        if (!absent)
            require(
                    db.exists(
                            """
                            select p.id from volunteer_profiles p left join memberships m on p.memberId=m.id
                            left join users u on m.userId=u.id left join trial_accounts t on t.userId=u.id and t.eventId=?
                            where p.id=? and p.active=1 and (m.id is null or (m.banned=0 and u.enabled=1
                            and (u.guest=0 or (t.status='APPROVED' and t.expiresAt>?))))
                            """,
                            a.num("eventId"),
                            a.num("profileId"),
                            db.now()),
                    "Inactive participant");
        if (absent
                ? (b.checkIn != null || b.checkOut != null)
                : (b.checkIn == null || b.checkOut != null && b.checkOut.isBefore(b.checkIn)))
            throw bad("Invalid attendance times");
        if (b.checkOut == null)
            require(
                    !db.exists("select id from ratings where assignmentId=?", id),
                    "Rated attendance must remain finalized");
        long worked = minutes(a.time("starts"), a.time("ends"), b.checkIn, b.checkOut);
        if (db.run(
                        "update attendance set status=?,checkIn=?,checkOut=?,workedMinutes=? where"
                                + " assignmentId=?",
                        b.status.name(),
                        b.checkIn,
                        b.checkOut,
                        worked,
                        id)
                == 0)
            db.run(
                    "insert into attendance(assignmentId,status,checkIn,checkOut,workedMinutes)"
                            + " values(?,?,?,?,?)",
                    id,
                    b.status.name(),
                    b.checkIn,
                    b.checkOut,
                    worked);
        db.audit("ATTENDANCE_" + b.status, id);
        if (absent)
            db.run(
                    """
                    insert into notifications(userId,message,createdAt)
                    select m.userId,?,? from memberships m join events e on e.orgId=m.orgId where e.id=? and m.roleName='ORGANIZER'
                    """,
                    "Absence on shift " + a.num("shiftId") + "; review coverage",
                    db.now(),
                    a.num("eventId"));
        long profile = a.num("profileId");
        if (worked > 0
                && !db.exists(
                        "select id from rewards where profileId=? and badge='First shift'",
                        profile))
            db.run("insert into rewards(profileId,badge) values(?,'First shift')", profile);
        return db.one("select * from attendance where assignmentId=?", id);
    }

    public Object event(long id) {
        access.staff(id, false);
        return db.list(
                "select h.*,s.code,p.displayName from attendance h join assignments a on"
                    + " a.id=h.assignmentId join shifts s on s.id=a.shiftId join volunteer_profiles"
                    + " p on p.id=a.profileId where s.eventId=?",
                id);
    }

    public Object report(long id) {
        return event(id);
    }

    public Object stats(long id) {
        access.staff(id, false);
        return db.one(
                "select count(*) assignments,count(h.checkOut)"
                    + " completed,coalesce(sum(h.workedMinutes),0) workedMinutes from shifts s join"
                    + " assignments a on a.shiftId=s.id left join attendance h on"
                    + " h.assignmentId=a.id where s.eventId=? and a.active=1",
                id);
    }

    public Object mine() {
        return db.list(
                "select h.*,s.code,s.eventId from attendance h join assignments a on"
                    + " a.id=h.assignmentId join shifts s on s.id=a.shiftId join volunteer_profiles"
                    + " p on p.id=a.profileId join memberships m on m.id=p.memberId where"
                    + " m.userId=?",
                db.me());
    }

    public List<PublicShift> schedule(long id) {
        require(access.visible(id).yes("schedulePublished"), "Schedule unpublished");
        var rows =
                db.list(
                        """
                        select s.code,s.minimum,s.maximum,p.displayName,coalesce(h.workedMinutes,0) workedMinutes
                        from shifts s left join assignments a on a.shiftId=s.id and a.active=1
                        left join volunteer_profiles p on p.id=a.profileId left join attendance h on h.assignmentId=a.id
                        where s.eventId=? order by s.starts,s.code,a.id
                        """,
                        id);
        Map<String, List<Db.Row>> groups = new LinkedHashMap<>();
        for (var r : rows) groups.computeIfAbsent(r.str("code"), k -> new ArrayList<>()).add(r);
        return groups.values().stream()
                .map(
                        group -> {
                            var s = group.getFirst();
                            var names =
                                    group.stream()
                                            .map(r -> r.str("displayName"))
                                            .filter(Objects::nonNull)
                                            .map(
                                                    n ->
                                                            n.matches("[\\p{L} .'-]{1,60}")
                                                                    ? n
                                                                    : "Volunteer")
                                            .toList();
                            int min = (int) s.num("minimum");
                            return new PublicShift(
                                    s.str("code"),
                                    names,
                                    names.size(),
                                    min,
                                    (int) s.num("maximum"),
                                    Math.max(0, min - names.size()),
                                    group.stream().mapToLong(r -> r.num("workedMinutes")).sum());
                        })
                .toList();
    }

    public int rate(long id, Rating b) {
        db.lock();
        access.assignment(id);
        require(
                db.exists(
                        "select id from attendance where assignmentId=? and checkOut is not null",
                        id),
                "Checkout required");
        if (db.run("update ratings set score=? where assignmentId=?", b.score, id) == 0)
            db.run("insert into ratings(assignmentId,score) values(?,?)", id, b.score);
        return b.score;
    }

    public long feedback(long id, Feedback b) {
        var e = access.event(id);
        require(
                db.exists(
                        "select h.id from attendance h join assignments a on a.id=h.assignmentId"
                            + " join shifts s on s.id=a.shiftId where s.eventId=? and a.profileId=?"
                            + " and h.checkOut is not null",
                        id,
                        access.own(e.num("orgId"))),
                "Checkout required");
        return db.insert(
                "insert into feedback(eventId,userId,score,comments) values(?,?,?,?)",
                id,
                db.me(),
                b.score,
                b.comments);
    }
}
