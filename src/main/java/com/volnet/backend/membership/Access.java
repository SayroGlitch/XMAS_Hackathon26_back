package com.volnet.backend.membership;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class Access {
    private final Db db;

    public void regular() {
        allow(db.exists("select id from users where id=? and enabled=1 and guest=0", db.me()));
    }

    public Db.Row member(long org) {
        return db
                .list(
                        "select * from memberships where orgId=? and userId=? and banned=0",
                        org,
                        db.me())
                .stream()
                .findFirst()
                .orElseThrow(
                        () ->
                                new org.springframework.security.access.AccessDeniedException(
                                        "Membership required"));
    }

    @org.springframework.security.access.prepost.PreAuthorize("isAuthenticated()")
    public void owner(long org) {
        allow("ORGANIZER".equals(member(org).str("roleName")));
    }

    public Db.Row event(long id) {
        return db.one("select * from events where id=?", id);
    }

    public Db.Row staff(long id, boolean organizerOnly) {
        var e = event(id);
        var m = member(e.num("orgId"));
        allow(
                "ORGANIZER".equals(m.str("roleName"))
                        || (!organizerOnly
                                && "COORDINATOR".equals(m.str("roleName"))
                                && db.exists(
                                        "select id from event_coordinators where eventId=? and"
                                                + " memberId=?",
                                        id,
                                        m.id())));
        return e;
    }

    public Db.Row visible(long id) {
        return db.one(
                "select * from events where id=? and visibility='PUBLIC' and status in"
                        + " ('PUBLISHED','IN_PROGRESS','COMPLETED')",
                id);
    }

    public long enroll(long org, long user, String role) {
        var u =
                db.one(
                        "select displayName from users where id=? and enabled=1 and guest=?",
                        user,
                        role.equals("GUEST"));
        long m =
                db.insert(
                        "insert into memberships(orgId,userId,roleName) values(?,?,?)",
                        org,
                        user,
                        role);
        return db.insert(
                "insert into volunteer_profiles(orgId,memberId,displayName) values(?,?,?)",
                org,
                m,
                u.str("displayName"));
    }

    public long own(long org) {
        var m = member(org);
        return db.one("select id from volunteer_profiles where memberId=? and active=1", m.id())
                .id();
    }

    public long shiftEvent(long id) {
        return db.one("select eventId from shifts where id=?", id).num("eventId");
    }

    public Db.Row assignment(long id) {
        var a =
                db.one(
                        "select a.*,s.eventId,s.starts,s.ends from assignments a join shifts s on"
                                + " a.shiftId=s.id where a.id=? and a.active=1",
                        id);
        staff(a.num("eventId"), false);
        return a;
    }
}
