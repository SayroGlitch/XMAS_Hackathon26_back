package com.volnet.backend.penalty;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import java.time.*;

@Service
@RequiredArgsConstructor
public class Penalties {
    private final Db db;

    public static boolean late(Instant now, Instant start, long hours) {
        return !now.plus(Duration.ofHours(hours)).isBefore(start);
    }

    public void commitment(
            long org, Instant start, String incident, String reason, boolean confirmed) {
        var m =
                db.one(
                        "select m.id,o.lateHours from memberships m join organizations o on"
                                + " o.id=m.orgId where orgId=? and userId=?",
                        org,
                        db.me());
        if (late(db.now(), start, m.num("lateHours"))) {
            require(
                    confirmed,
                    "Confirm loss of one chance and one rating point. Zero chances triggers a"
                            + " ban.");
            apply(m.id(), incident, reason);
        }
    }

    public boolean apply(long member, String incident, String reason) {
        if (db.exists("select id from penalties where memberId=? and incident=?", member, incident))
            return false;
        db.run(
                "insert into penalties(memberId,incident,reason) values(?,?,?)",
                member,
                incident,
                reason);
        db.run(
                "update memberships set banned=case when chances<=1 then 1 else banned"
                        + " end,chances=case when chances>0 then chances-1 else 0 end where id=?",
                member);
        db.audit("PENALTY", member);
        return true;
    }
}
