package com.volnet.backend.scheduling;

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
public class ScheduleService {
    private final Db db;
    private final com.volnet.backend.membership.Access access;
    private final tools.jackson.databind.ObjectMapper json;

    record Version(@Positive long versionId) {}

    record Preview(long versionId, Planner.Plan plan) {}

    public record Assignment(@Positive long shiftId, @Positive long profileId) {}

    private void writable(long id, boolean owner) {
        var e = access.staff(id, owner);
        require(
                Set.of("DRAFT", "PUBLISHED", "IN_PROGRESS").contains(e.str("status")),
                "Event closed");
    }

    public Preview generate(long id) {
        db.lock();
        writable(id, true);
        var plan = new Planner(db, id, true).generate();
        long version =
                db.insert(
                        "insert into schedule_versions(eventId,createdAt,snapshot,status)"
                                + " values(?,?,?,'PREVIEW')",
                        id,
                        db.now(),
                        json.writeValueAsString(plan));
        return new Preview(version, plan);
    }

    public Object assignments(long id) {
        access.staff(id, false);
        return db.list(
                "select a.*,s.code,p.displayName from assignments a join shifts s on s.id=a.shiftId"
                        + " join volunteer_profiles p on p.id=a.profileId where s.eventId=? and"
                        + " a.active=1 order by s.starts,s.code,a.id",
                id);
    }

    public Planner.Plan coverage(long id) {
        access.staff(id, false);
        return new Planner(db, id, false).summary();
    }

    public Planner.Plan report(long id) {
        return coverage(id);
    }

    public Planner.Plan confirm(long id, Version b) {
        db.lock();
        writable(id, true);
        var version =
                db.one(
                        "select snapshot from schedule_versions where id=? and eventId=? and"
                                + " status='PREVIEW'",
                        b.versionId,
                        id);
        var plan = new Planner(db, id, true).generate();
        require(
                json.writeValueAsString(plan).equals(version.str("snapshot")),
                "Preview changed. Regenerate.");
        require(plan.conflicts().isEmpty(), "Resolve locked conflicts");
        var additions = new LinkedHashSet<>(plan.assignments());
        for (var a :
                db.list(
                        "select a.* from assignments a join shifts s on s.id=a.shiftId where"
                                + " s.eventId=? and a.active=1",
                        id)) {
            if (!additions.remove(new Planner.Pick(a.num("shiftId"), a.num("profileId"))))
                retire(a.id());
        }
        for (var p : additions) insert(p.shiftId(), p.profileId());
        db.run("update schedule_versions set status='CONFIRMED' where id=?", b.versionId);
        db.run("update events set schedulePublished=0 where id=?", id);
        return plan;
    }

    public long publish(long id) {
        db.lock();
        writable(id, true);
        var plan = coverage(id);
        require(plan.conflicts().isEmpty(), "Resolve conflicts first");
        db.run("update events set schedulePublished=1 where id=?", id);
        db.run(
                """
                insert into notifications(userId,message,createdAt)
                select distinct m.userId,?,? from memberships m join volunteer_profiles p on p.memberId=m.id
                join assignments a on a.profileId=p.id join shifts s on s.id=a.shiftId where s.eventId=? and a.active=1
                """,
                "Schedule published for event " + id,
                db.now(),
                id);
        return db.insert(
                "insert into schedule_versions(eventId,createdAt,snapshot,status)"
                        + " values(?,?,?,'PUBLISHED')",
                id,
                db.now(),
                json.writeValueAsString(plan));
    }

    public Object candidates(long id) {
        long event = access.shiftEvent(id);
        access.staff(event, false);
        return new Planner(db, event, false).candidates(id);
    }

    private long insert(long shift, long profile) {
        return db.insert("insert into assignments(shiftId,profileId) values(?,?)", shift, profile);
    }

    public long assign(long id, Assignment b) {
        db.lock();
        writable(id, false);
        require(
                new Planner(db, id, false).accepts(b.shiftId, b.profileId),
                "Unavailable, ineligible or full");
        return insert(b.shiftId, b.profileId);
    }

    public void retire(long id) {
        require(
                db.run(
                                "update assignments set active=0 where id=? and active=1 and"
                                        + " locked=0 and not exists(select 1 from attendance where"
                                        + " assignmentId=?)",
                                id,
                                id)
                        == 1,
                "Locked or attended");
    }

    public long replace(long id, Assignment b) {
        db.lock();
        var a = access.assignment(id);
        retire(id);
        return assign(a.num("eventId"), b);
    }

    public boolean remove(long id) {
        db.lock();
        access.assignment(id);
        retire(id);
        return true;
    }

    private int setLock(long id, boolean locked) {
        db.lock();
        access.staff(access.assignment(id).num("eventId"), true);
        return db.run("update assignments set locked=? where id=?", locked, id);
    }

    public int lock(long id) {
        return setLock(id, true);
    }

    public int unlock(long id) {
        return setLock(id, false);
    }

    public Object mine() {
        return db.list(
                """
                select a.id,s.id shiftId,s.eventId,s.code,s.positionName,s.starts,s.ends,e.title,e.zone
                from assignments a join shifts s on s.id=a.shiftId join events e on e.id=s.eventId
                join volunteer_profiles p on p.id=a.profileId join memberships m on m.id=p.memberId
                where m.userId=? and m.banned=0 and a.active=1 and e.schedulePublished=1 and e.status not in ('DRAFT','CANCELLED')
                order by s.starts
                """,
                db.me());
    }

    public Object calendar() {
        return mine();
    }
}
