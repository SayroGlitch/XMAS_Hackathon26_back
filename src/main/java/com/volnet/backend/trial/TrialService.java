package com.volnet.backend.trial;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.application.ParticipationService;
import com.volnet.backend.auth.AuthService;
import com.volnet.backend.common.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
@RequiredArgsConstructor
public class TrialService {
    private final Db db;
    private final com.volnet.backend.membership.Access access;
    private final AuthService auth;
    private final ParticipationService participation;

    record Trial(
            @NotNull @Valid AuthService.Registration account,
            @NotNull @Valid ParticipationService.Availability availability) {}

    record Tracking(@NotBlank String token) {}

    public Object request(long id, Trial b) {
        db.lock();
        var e = access.visible(id);
        require(
                "PUBLISHED".equals(e.str("status")) && db.now().isBefore(e.time("starts")),
                "Trial registration closed");
        long uid = auth.register(b.account, true);
        String token = AuthService.token();
        long trial =
                db.insert(
                        "insert into"
                            + " trial_accounts(eventId,userId,tracking,status,expiresAt,availability,preference)"
                            + " values(?,?,?,'PENDING',?,?,?)",
                        id,
                        uid,
                        AuthService.digest(token),
                        e.time("ends").plusSeconds(86400),
                        b.availability.availability(),
                        b.availability.preference());
        return Map.of("trialId", trial, "token", token);
    }

    public Object track(Tracking b) {
        return db.one(
                "select id,eventId,status,expiresAt from trial_accounts where tracking=?",
                AuthService.digest(b.token));
    }

    public Object mine() {
        return db.one(
                "select id,eventId,status,expiresAt from trial_accounts where userId=?", db.me());
    }

    public Object list(long id) {
        access.staff(id, true);
        return db.list(
                "select t.id,t.status,t.expiresAt,t.availability,u.displayName from trial_accounts"
                        + " t join users u on u.id=t.userId where t.eventId=?",
                id);
    }

    Db.Row manage(long id, String state) {
        db.lock();
        var t = db.one("select * from trial_accounts where id=? and status=?", id, state);
        access.staff(t.num("eventId"), true);
        db.audit("TRIAL_DECISION", id);
        return t;
    }

    public long approve(long id) {
        var t = manage(id, "PENDING");
        var e = access.event(t.num("eventId"));
        require(
                db.now().isBefore(e.time("ends")) && "PUBLISHED".equals(e.str("status")),
                "Event closed");
        db.run("update users set enabled=1 where id=?", t.num("userId"));
        db.run("update trial_accounts set status='APPROVED' where id=?", id);
        long p = access.enroll(e.num("orgId"), t.num("userId"), "GUEST");
        return participation.enroll(
                e,
                p,
                new ParticipationService.Availability(t.str("availability"), t.str("preference")),
                "APPROVED");
    }

    public int validate(long id) {
        var t = manage(id, "APPROVED");
        long uid = t.num("userId");
        require(
                db.exists(
                        """
                        select h.id from attendance h join assignments a on a.id=h.assignmentId join volunteer_profiles p on p.id=a.profileId
                        join memberships m on m.id=p.memberId where m.userId=? and h.checkOut is not null
                        """,
                        uid),
                "Checkout required");
        db.run("update memberships set roleName='VOLUNTEER' where userId=?", uid);
        db.run("update users set guest=0 where id=?", uid);
        auth.revoke(uid);
        return db.run("update trial_accounts set status='VALIDATED' where id=?", id);
    }

    int erase(Db.Row t, String state) {
        long uid = t.num("userId");
        auth.revoke(uid);
        db.run(
                "update users set email=?,displayName='Anonymous',passwordHash='!',enabled=0 where"
                        + " id=?",
                UUID.randomUUID() + "@deleted.invalid",
                uid);
        db.run(
                "update volunteer_profiles set displayName='Anonymous',active=0 where memberId in"
                        + " (select id from memberships where userId=?)",
                uid);
        db.run(
                "update assignments set active=0 where profileId in (select p.id from"
                        + " volunteer_profiles p join memberships m on m.id=p.memberId where"
                        + " m.userId=?) and id not in (select assignmentId from attendance)",
                uid);
        db.run(
                "update applications set preference=null where profileId in (select p.id from"
                        + " volunteer_profiles p join memberships m on m.id=p.memberId where"
                        + " m.userId=?)",
                uid);
        db.run("update feedback set comments=null where userId=?", uid);
        db.run("update volunteer_requests set reason='Removed' where userId=?", uid);
        db.run(
                "update availabilities set original=null where applicationId in (select a.id from"
                        + " applications a join volunteer_profiles p on p.id=a.profileId join"
                        + " memberships m on m.id=p.memberId where m.userId=?)",
                uid);
        return db.run(
                "update trial_accounts set status=?,availability=null,preference=null where id=?",
                state,
                t.id());
    }

    public int delete(long id) {
        return erase(manage(id, "APPROVED"), "DELETED");
    }

    public int reject(long id) {
        return erase(manage(id, "PENDING"), "REJECTED");
    }
}
