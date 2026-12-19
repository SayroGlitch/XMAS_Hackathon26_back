package com.volnet.backend.request;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;
import com.volnet.backend.scheduling.ScheduleService;

import jakarta.validation.constraints.*;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
@RequiredArgsConstructor
public class ChangeService {
    private final Db db;
    private final com.volnet.backend.membership.Access access;
    private final ScheduleService schedules;
    private final com.volnet.backend.penalty.Penalties penalties;

    enum Kind {
        SWAP,
        REPLACEMENT,
        APPEAL,
        ADMIN,
        REPORT,
        TRIAL_RECOMMENDATION
    }

    record Change(
            @Positive long eventId,
            @NotNull Kind kind,
            @NotBlank @Size(max = 1000) String reason,
            Long assignmentId,
            Long otherId,
            Long candidateId,
            Boolean confirmed) {}

    record Decision(boolean approve) {}

    private Db.Row assignment(long event, Long id) {
        return db.one(
                """
                select a.*,s.starts,m.userId from assignments a join shifts s on s.id=a.shiftId
                join volunteer_profiles p on p.id=a.profileId join memberships m on m.id=p.memberId
                where a.id=? and s.eventId=? and a.active=1 and a.locked=0
                and not exists(select 1 from attendance where assignmentId=a.id)
                """,
                id,
                event);
    }

    public long create(Change b) {
        db.lock();
        var e = access.event(b.eventId);
        long org = e.num("orgId");
        Long candidate = null, participant = null, source = null, other = null;
        if (b.kind == Kind.SWAP || b.kind == Kind.REPLACEMENT) {
            access.regular();
            var a = assignment(b.eventId, b.assignmentId);
            allow(a.num("profileId") == access.own(org));
            source = a.id();
            require(
                    !db.exists(
                            "select id from volunteer_requests where assignmentId=? and"
                                    + " status='OPEN'",
                            source),
                    "Already requested");
            if (b.kind == Kind.SWAP) {
                var target = assignment(b.eventId, b.otherId);
                candidate = target.num("profileId");
                other = target.id();
            } else candidate = b.candidateId;
            var m =
                    db.one(
                            "select m.userId from memberships m join volunteer_profiles p on"
                                + " p.memberId=m.id join applications a on a.profileId=p.id where"
                                + " a.eventId=? and p.id=? and m.banned=0 and a.status='APPROVED'",
                            b.eventId,
                            candidate);
            participant = m.num("userId");
            allow(participant != db.me());
            penalties.commitment(
                    org,
                    a.time("starts"),
                    "assignment:" + source,
                    b.reason,
                    Boolean.TRUE.equals(b.confirmed));
        } else if (b.kind == Kind.APPEAL) {
            allow(db.exists("select id from memberships where orgId=? and userId=?", org, db.me()));
        } else access.staff(b.eventId, false);
        long id =
                db.insert(
                        "insert into"
                            + " volunteer_requests(eventId,userId,kind,reason,assignmentId,otherId,candidateId)"
                            + " values(?,?,?,?,?,?,?)",
                        b.eventId,
                        db.me(),
                        b.kind.name(),
                        b.reason,
                        source,
                        other,
                        candidate);
        if (participant != null) {
            db.run(
                    "insert into request_participants(requestId,userId) values(?,?)",
                    id,
                    participant);
            db.notifyUser(participant, "Confirm change request " + id);
        }
        db.run(
                "insert into notifications(userId,message,createdAt) select userId,?,? from"
                        + " memberships where orgId=? and roleName='ORGANIZER'",
                (source == null ? "Review request " : "Staffing risk, request ") + id,
                db.now(),
                org);
        return id;
    }

    public Object list(Long eventId) {
        if (eventId == null)
            return db.list(
                    "select r.id,r.eventId,r.kind,r.status from volunteer_requests r left join"
                            + " request_participants p on p.requestId=r.id where r.userId=? or"
                            + " p.userId=?",
                    db.me(),
                    db.me());
        access.staff(eventId, false);
        return db.list(
                "select id,eventId,kind,status from volunteer_requests where eventId=?", eventId);
    }

    public Db.Row get(long id) {
        var r = db.one("select * from volunteer_requests where id=?", id);
        if (r.num("userId") != db.me()) {
            if (db.exists(
                    "select id from request_participants where requestId=? and userId=?",
                    id,
                    db.me())) r.remove("reason");
            else access.staff(r.num("eventId"), r.get("assignmentId") == null);
        }
        return r;
    }

    public int confirm(long id) {
        db.lock();
        var r = get(id);
        allow(
                r.get("candidateId") != null
                        && access.own(access.event(r.num("eventId")).num("orgId"))
                                == r.num("candidateId"));
        require("OPEN".equals(r.str("status")), "Request closed");
        return db.run(
                "update request_participants set confirmed=1 where requestId=? and userId=?",
                id,
                db.me());
    }

    public int cancel(long id) {
        db.lock();
        allow(get(id).num("userId") == db.me());
        return db.run(
                "update volunteer_requests set status='CANCELLED' where id=? and status='OPEN'",
                id);
    }

    public int decide(long id, Decision b) {
        db.lock();
        var r = get(id);
        long event = r.num("eventId");
        access.staff(event, r.get("assignmentId") == null);
        allow(
                r.num("userId") != db.me()
                        && !db.exists(
                                "select id from request_participants where requestId=? and"
                                        + " userId=?",
                                id,
                                db.me()));
        require("OPEN".equals(r.str("status")), "Request closed");
        if (b.approve && r.get("assignmentId") != null) {
            require(
                    db.exists(
                            "select id from request_participants where requestId=? and confirmed=1",
                            id),
                    "Participant must confirm");
            var a = assignment(event, r.num("assignmentId"));
            schedules.retire(a.id());
            if (r.get("otherId") != null) {
                var target = assignment(event, r.num("otherId"));
                schedules.retire(target.id());
                schedules.assign(
                        event,
                        new ScheduleService.Assignment(target.num("shiftId"), a.num("profileId")));
            }
            schedules.assign(
                    event, new ScheduleService.Assignment(a.num("shiftId"), r.num("candidateId")));
        }
        String state = b.approve ? "APPROVED" : "REJECTED";
        db.notifyUser(r.num("userId"), "Request " + id + " " + state);
        db.audit("REQUEST_" + state, id);
        return db.run("update volunteer_requests set status=? where id=?", state, id);
    }
}
