package com.volnet.backend.application;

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
public class ParticipationService {
    private final Db db;
    private final com.volnet.backend.membership.Access access;
    private final com.volnet.backend.availability.AvailabilityParserService parser;
    private final com.volnet.backend.penalty.Penalties penalties;

    public record Availability(
            @Size(max = 2000) String availability, @Size(max = 120) String preference) {}

    record Invite(@Positive long profileId) {}

    record Reason(@NotBlank @Size(max = 1000) String reason, Boolean confirmed) {}

    public long enroll(Db.Row e, long profile, Availability b, String status) {
        long id =
                db.insert(
                        "insert into applications(eventId,profileId,preference,status)"
                                + " values(?,?,?,?)",
                        e.id(),
                        profile,
                        b.preference,
                        status);
        windows(id, e, b);
        return id;
    }

    void windows(long id, Db.Row e, Availability b) {
        var times = parser.parse(b.availability, e);
        if (times.isEmpty())
            db.run(
                    "insert into availabilities(applicationId,original) values(?,?)",
                    id,
                    b.availability);
        for (var t : times)
            db.run(
                    "insert into availabilities(applicationId,original,starts,ends)"
                            + " values(?,?,?,?)",
                    id,
                    b.availability,
                    t.starts(),
                    t.ends());
    }

    public long apply(long id, Availability b) {
        db.lock();
        access.regular();
        var e = access.visible(id);
        require(
                "PUBLISHED".equals(e.str("status"))
                        && db.now()
                                .isBefore(
                                        e.time("deadline") == null
                                                ? e.time("starts")
                                                : e.time("deadline")),
                "Registration closed");
        long org = e.num("orgId");
        if (!db.exists("select id from memberships where orgId=? and userId=?", org, db.me()))
            access.enroll(org, db.me(), "VOLUNTEER");
        return enroll(e, access.own(org), b, "PENDING");
    }

    public Object applications(long id) {
        access.staff(id, false);
        return db.list(
                "select a.*,p.displayName,v.starts,v.ends from applications a join"
                        + " volunteer_profiles p on p.id=a.profileId left join availabilities v on"
                        + " v.applicationId=a.id where a.eventId=?",
                id);
    }

    public Object mine() {
        return db.list(
                "select a.*,v.original,v.starts,v.ends from applications a join volunteer_profiles"
                        + " p on p.id=a.profileId join memberships m on m.id=p.memberId left join"
                        + " availabilities v on v.applicationId=a.id where m.userId=?",
                db.me());
    }

    Db.Row mutable(long id) {
        db.lock();
        var a = db.one("select * from applications where id=?", id);
        require(!Set.of("WITHDRAWN", "REJECTED").contains(a.str("status")), "Application closed");
        require(
                !db.exists(
                        "select a.id from assignments a join shifts s on s.id=a.shiftId where"
                                + " a.active=1 and s.eventId=? and a.profileId=?",
                        a.num("eventId"),
                        a.num("profileId")),
                "Request a swap or replacement first");
        return a;
    }

    int decide(long id, String status) {
        var a = mutable(id);
        access.staff(a.num("eventId"), false);
        db.run(
                "insert into notifications(userId,message,createdAt) select m.userId,?,? from"
                    + " memberships m join volunteer_profiles p on p.memberId=m.id where p.id=?",
                "Application " + id + " " + status,
                db.now(),
                a.num("profileId"));
        return db.run("update applications set status=? where id=?", status, id);
    }

    public int approve(long id) {
        return decide(id, "APPROVED");
    }

    public int reject(long id) {
        return decide(id, "REJECTED");
    }

    public int waitlist(long id) {
        return decide(id, "WAITLISTED");
    }

    public int clarify(long id, Availability b) {
        var a = mutable(id);
        var e = access.staff(a.num("eventId"), true);
        allow(
                db.exists(
                        "select id from volunteer_profiles where id=? and memberId is null",
                        a.num("profileId")));
        db.audit("CLARIFY", id);
        return replaceWindows(id, b, e);
    }

    public int update(long id, Availability b) {
        var a = mutable(id);
        var e = access.event(a.num("eventId"));
        allow(access.own(e.num("orgId")) == a.num("profileId"));
        return replaceWindows(id, b, e);
    }

    private int replaceWindows(long id, Availability b, Db.Row e) {
        db.run("delete from availabilities where applicationId=?", id);
        windows(id, e, b);
        return db.run("update applications set preference=? where id=?", b.preference, id);
    }

    public int withdraw(long id, Reason b) {
        var a = mutable(id);
        var e = access.event(a.num("eventId"));
        allow(access.own(e.num("orgId")) == a.num("profileId"));
        require(
                "PENDING".equals(a.str("status"))
                        || "APPROVED".equals(a.str("status"))
                        || "WAITLISTED".equals(a.str("status")),
                "No commitment");
        penalties.commitment(
                e.num("orgId"),
                e.time("starts"),
                "withdraw:" + id,
                b.reason,
                Boolean.TRUE.equals(b.confirmed));
        db.run(
                "insert into volunteer_requests(eventId,userId,kind,reason,status)"
                        + " values(?,?,'WITHDRAW',?,'APPROVED')",
                e.id(),
                db.me(),
                b.reason);
        return db.run("update applications set status='WITHDRAWN' where id=?", id);
    }

    public long invite(long id, Invite b) {
        var e = access.staff(id, false);
        var m =
                db.one(
                        "select m.userId from volunteer_profiles p join memberships m on"
                                + " m.id=p.memberId where p.orgId=? and p.id=? and m.banned=0 and"
                                + " m.roleName<>'GUEST'",
                        e.num("orgId"),
                        b.profileId);
        db.notifyUser(m.num("userId"), "Invitation to event " + id);
        return db.insert("insert into invitations(eventId,profileId) values(?,?)", id, b.profileId);
    }

    Object reply(long id, Availability b) {
        db.lock();
        var i = db.one("select * from invitations where id=? and status='PENDING'", id);
        var e = access.event(i.num("eventId"));
        allow(access.own(e.num("orgId")) == i.num("profileId"));
        db.run(
                "update invitations set status=? where id=?",
                b == null ? "DECLINED" : "ACCEPTED",
                id);
        if (b == null) return true;
        require("PUBLISHED".equals(e.str("status")), "Event closed");
        return enroll(e, i.num("profileId"), b, "APPROVED");
    }

    public Object accept(long id, Availability b) {
        return reply(id, b);
    }

    public Object decline(long id) {
        return reply(id, null);
    }

    public Object invitations() {
        return db.list(
                "select i.* from invitations i join volunteer_profiles p on p.id=i.profileId join"
                        + " memberships m on m.id=p.memberId where m.userId=?",
                db.me());
    }
}
