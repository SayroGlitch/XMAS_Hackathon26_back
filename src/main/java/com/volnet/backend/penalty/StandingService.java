package com.volnet.backend.penalty;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.constraints.*;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
@RequiredArgsConstructor
public class StandingService {
    private final Db db;
    private final com.volnet.backend.membership.Access access;
    private final Penalties penalties;

    record Incident(
            @NotBlank @Size(max = 120) String incident,
            @NotBlank @Size(max = 1000) String reason) {}

    record Chances(@Min(0) @Max(3) int chances) {}

    public record Statistics(
            long orgId,
            long workedMinutes,
            double workedHours,
            long completedShifts,
            long completedEvents,
            Double averageRating,
            Double rating,
            long penalties,
            long chances,
            long xp) {}

    void manage(long id) {
        db.lock();
        var m = db.one("select orgId,roleName from memberships where id=?", id);
        access.owner(m.num("orgId"));
        allow(!"ORGANIZER".equals(m.str("roleName")));
    }

    public Object mine() {
        return db.list(
                "select p.*,m.orgId from penalties p join memberships m on m.id=p.memberId where"
                        + " m.userId=?",
                db.me());
    }

    public boolean penalize(long id, Incident b) {
        manage(id);
        return penalties.apply(id, "manual:" + b.incident, b.reason);
    }

    public int reset(long id) {
        manage(id);
        db.audit("RESET", id);
        db.run("update penalties set active=0 where memberId=?", id);
        return db.run("update memberships set chances=3 where id=?", id);
    }

    public int reverse(long id) {
        db.lock();
        var p = db.one("select memberId from penalties where id=? and active=1", id);
        long m = p.num("memberId");
        manage(m);
        db.audit("REVERSE", id);
        db.run("update penalties set active=0 where id=?", id);
        return db.run("update memberships set chances=chances+1 where id=? and chances<3", m);
    }

    public int chances(long id, Chances b) {
        manage(id);
        db.audit("CHANCES", id);
        return db.run(
                "update memberships set chances=?,banned=case when ?=0 then 1 else banned end where"
                        + " id=?",
                b.chances,
                b.chances,
                id);
    }

    public int ban(long id) {
        manage(id);
        db.audit("BAN", id);
        return db.run("update memberships set banned=1 where id=?", id);
    }

    public int unban(long id) {
        manage(id);
        db.audit("UNBAN", id);
        return db.run("update memberships set banned=0 where id=?", id);
    }

    public Object rewards() {
        return db.list(
                "select r.*,p.orgId from rewards r join volunteer_profiles p on p.id=r.profileId"
                        + " join memberships m on m.id=p.memberId where m.userId=?",
                db.me());
    }

    public Object ratings() {
        return db.list(
                "select r.*,p.orgId from ratings r join assignments a on a.id=r.assignmentId join"
                        + " volunteer_profiles p on p.id=a.profileId join memberships m on"
                        + " m.id=p.memberId where m.userId=?",
                db.me());
    }

    public List<Statistics> stats() {
        return db
                .list(
                        """
                        select m.orgId,m.chances,coalesce(sum(h.workedMinutes),0) minutesWorked,count(h.checkOut) completed,
                        count(distinct case when h.checkOut is not null then s.eventId end) eventsCompleted,
                        avg(cast(r.score as float)) score,(select count(*) from penalties x where x.memberId=m.id and x.active=1) points
                        from memberships m join volunteer_profiles p on p.memberId=m.id
                        left join assignments a on a.profileId=p.id left join shifts s on s.id=a.shiftId
                        left join attendance h on h.assignmentId=a.id left join ratings r on r.assignmentId=a.id
                        where m.userId=? group by m.orgId,m.chances,m.id
                        """,
                        db.me())
                .stream()
                .map(
                        row -> {
                            Double avg =
                                    row.get("score") == null
                                            ? null
                                            : ((Number) row.get("score")).doubleValue();
                            long mins = row.num("minutesWorked"), points = row.num("points");
                            return new Statistics(
                                    row.num("orgId"),
                                    mins,
                                    mins / 60d,
                                    row.num("completed"),
                                    row.num("eventsCompleted"),
                                    avg,
                                    avg == null ? null : Math.max(0, avg - points),
                                    points,
                                    row.num("chances"),
                                    mins / 6);
                        })
                .toList();
    }

    public Object notifications() {
        return db.list("select * from notifications where userId=? order by id desc", db.me());
    }

    public int mark(long id) {
        return db.run("update notifications set seen=1 where userId=? and id=?", db.me(), id);
    }

    public int all() {
        return db.run("update notifications set seen=1 where userId=?", db.me());
    }
}
