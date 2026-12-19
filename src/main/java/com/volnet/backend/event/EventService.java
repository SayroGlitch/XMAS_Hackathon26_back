package com.volnet.backend.event;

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
public class EventService {
    private final Db db;
    private final com.volnet.backend.membership.Access access;

    @org.springframework.beans.factory.annotation.Value("${volnet.zone}")
    String defaultZone;

    enum Visibility {
        PUBLIC,
        PRIVATE
    }

    record Event(
            @Positive long orgId,
            @NotBlank String title,
            String description,
            String location,
            String imageUrl,
            String zone,
            @NotNull Instant starts,
            @NotNull Instant ends,
            Instant deadline,
            @NotNull Visibility visibility) {}

    record Coordinator(@Positive long memberId) {}

    record Shift(
            @NotBlank String code,
            @NotBlank String positionName,
            @NotNull Instant starts,
            @NotNull Instant ends,
            @Min(0) int minimum,
            @Positive int maximum) {}

    record PublicEvent(
            long id,
            long orgId,
            String title,
            String description,
            String location,
            String imageUrl,
            Instant starts,
            Instant ends,
            String zone,
            Instant deadline,
            String visibility,
            String status,
            boolean schedulePublished) {
        static PublicEvent from(Db.Row row) {
            return new PublicEvent(
                    row.id(),
                    row.num("orgId"),
                    row.str("title"),
                    row.str("description"),
                    row.str("location"),
                    row.str("imageUrl"),
                    row.time("starts"),
                    row.time("ends"),
                    row.str("zone"),
                    row.time("deadline"),
                    row.str("visibility"),
                    row.str("status"),
                    row.yes("schedulePublished"));
        }
    }

    record Page(int page, int size, List<PublicEvent> items) {}

    private Page list(
            boolean staff,
            String q,
            String status,
            Long orgId,
            Instant from,
            Instant to,
            Integer page,
            Integer size,
            String sort) {
        int p = page == null ? 0 : page, n = size == null ? 20 : size;
        if (p < 0 || n < 1 || n > 100) throw bad("Invalid pagination");
        String sql =
                "select e.* from events e where ((visibility='PUBLIC' and status in"
                        + " ('PUBLISHED','IN_PROGRESS','COMPLETED'))";
        List<Object> args = new ArrayList<>();
        if (staff) {
            sql +=
                    """
                     or exists(select 1 from memberships m where m.orgId=e.orgId and m.userId=? and m.banned=0
                     and (m.roleName='ORGANIZER' or (m.roleName='COORDINATOR' and exists
                     (select 1 from event_coordinators c where c.memberId=m.id and c.eventId=e.id))))
                    """;
            args.add(db.me());
        }
        sql += ")";
        if (q != null) {
            sql += " and lower(title) like ?";
            args.add("%" + q.toLowerCase(Locale.ROOT) + "%");
        }
        if (status != null) {
            sql += " and status=?";
            args.add(status);
        }
        if (orgId != null) {
            sql += " and orgId=?";
            args.add(orgId);
        }
        if (from != null) {
            sql += " and ends>?";
            args.add(from);
        }
        if (to != null) {
            sql += " and starts<?";
            args.add(to);
        }
        sql +=
                " order by "
                        + ("title".equals(sort)
                                ? "title"
                                : "-starts".equals(sort) ? "starts desc" : "starts")
                        + ",id offset ? rows fetch next ? rows only";
        args.add((long) p * n);
        args.add(n);
        return new Page(
                p, n, db.list(sql, args.toArray()).stream().map(PublicEvent::from).toList());
    }

    public Page browse(
            String q,
            String status,
            Long orgId,
            Instant from,
            Instant to,
            Integer page,
            Integer size,
            String sort) {
        return list(false, q, status, orgId, from, to, page, size, sort);
    }

    public Page search(
            String q,
            String status,
            Long orgId,
            Instant from,
            Instant to,
            Integer page,
            Integer size,
            String sort) {
        return list(true, q, status, orgId, from, to, page, size, sort);
    }

    public PublicEvent details(long id) {
        return PublicEvent.from(access.visible(id));
    }

    public Db.Row get(long id) {
        var e = access.event(id);
        if ("PUBLIC".equals(e.str("visibility"))
                && Set.of("PUBLISHED", "IN_PROGRESS", "COMPLETED").contains(e.str("status")))
            return e;
        return access.staff(id, false);
    }

    String validate(Event b) {
        if (!b.starts.isBefore(b.ends) || b.deadline != null && b.deadline.isAfter(b.starts))
            throw bad("Invalid dates");
        return ZoneId.of(b.zone == null ? defaultZone : b.zone).getId();
    }

    public Db.Row create(Event b) {
        access.owner(b.orgId);
        return access.event(
                db.insert(
                        """
                        insert into events(orgId,title,description,location,imageUrl,zone,starts,ends,deadline,visibility,createdAt,updatedAt)
                        values(?,?,?,?,?,?,?,?,?,?,?,?)
                        """,
                        b.orgId,
                        b.title,
                        b.description,
                        b.location,
                        b.imageUrl,
                        validate(b),
                        b.starts,
                        b.ends,
                        b.deadline,
                        b.visibility.name(),
                        db.now(),
                        db.now()));
    }

    public Db.Row edit(long id, Event b) {
        db.lock();
        var e = access.staff(id, true);
        allow(b.orgId == e.num("orgId"));
        require(
                !db.exists(
                        "select id from shifts where eventId=? and (starts<? or ends>?)",
                        id,
                        b.starts,
                        b.ends),
                "Shift outside event");
        db.run(
                "update events set"
                    + " title=?,description=?,location=?,imageUrl=?,zone=?,starts=?,ends=?,deadline=?,visibility=?,updatedAt=?"
                    + " where id=?",
                b.title,
                b.description,
                b.location,
                b.imageUrl,
                validate(b),
                b.starts,
                b.ends,
                b.deadline,
                b.visibility.name(),
                db.now(),
                id);
        return access.event(id);
    }

    private Db.Row transition(long id, String status, String... allowed) {
        db.lock();
        var e = access.staff(id, true);
        require(List.of(allowed).contains(e.str("status")), "Invalid transition");
        db.run("update events set status=?,updatedAt=? where id=?", status, db.now(), id);
        db.audit(status, id);
        return access.event(id);
    }

    public Object publish(long id) {
        return transition(id, "PUBLISHED", "DRAFT");
    }

    public Object start(long id) {
        return transition(id, "IN_PROGRESS", "PUBLISHED");
    }

    public Object complete(long id) {
        return transition(id, "COMPLETED", "IN_PROGRESS", "PUBLISHED");
    }

    public Object cancel(long id) {
        return transition(id, "CANCELLED", "DRAFT", "PUBLISHED", "IN_PROGRESS");
    }

    public Object archive(long id) {
        return transition(id, "ARCHIVED", "DRAFT", "PUBLISHED", "CANCELLED", "COMPLETED");
    }

    public Object coordinators(long id) {
        access.staff(id, false);
        return db.list(
                "select c.memberId,u.displayName from event_coordinators c join memberships m on"
                        + " m.id=c.memberId join users u on u.id=m.userId where c.eventId=?",
                id);
    }

    public int detach(long id, long memberId) {
        db.lock();
        access.staff(id, true);
        return db.run(
                "delete from event_coordinators where eventId=? and memberId=?", id, memberId);
    }

    public long coordinate(long id, Coordinator b) {
        var e = access.staff(id, true);
        allow(
                db.exists(
                        "select id from memberships where orgId=? and id=? and"
                                + " roleName='COORDINATOR' and banned=0",
                        e.num("orgId"),
                        b.memberId));
        return db.insert(
                "insert into event_coordinators(eventId,memberId) values(?,?)", id, b.memberId);
    }

    public Object shifts(long id) {
        get(id);
        return db.list("select * from shifts where eventId=? order by starts,code", id);
    }

    public Object shift(long id) {
        get(access.shiftEvent(id));
        return db.one("select * from shifts where id=?", id);
    }

    public Object affected(long id) {
        access.staff(access.shiftEvent(id), true);
        return db.list(
                "select p.id,p.displayName from assignments a join volunteer_profiles p on"
                        + " p.id=a.profileId where a.shiftId=? and a.active=1",
                id);
    }

    public static void validateShift(Db.Row e, Shift b) {
        if (b.starts.isBefore(e.time("starts"))
                || b.ends.isAfter(e.time("ends"))
                || !b.starts.isBefore(b.ends)
                || b.minimum > b.maximum) throw bad("Invalid shift bounds");
    }

    public long add(long id, Shift b) {
        db.lock();
        validateShift(access.staff(id, true), b);
        return db.insert(
                "insert into shifts(eventId,code,positionName,starts,ends,minimum,maximum)"
                        + " values(?,?,?,?,?,?,?)",
                id,
                b.code,
                b.positionName,
                b.starts,
                b.ends,
                b.minimum,
                b.maximum);
    }

    private long editable(long id) {
        db.lock();
        long event = access.shiftEvent(id);
        access.staff(event, true);
        require(
                !db.exists("select id from assignments where shiftId=? and active=1", id),
                "Review affected volunteers and unassign first");
        return event;
    }

    public Object change(long id, Shift b) {
        validateShift(access.event(editable(id)), b);
        db.run(
                "update shifts set code=?,positionName=?,starts=?,ends=?,minimum=?,maximum=? where"
                        + " id=?",
                b.code,
                b.positionName,
                b.starts,
                b.ends,
                b.minimum,
                b.maximum,
                id);
        return shift(id);
    }

    public int remove(long id) {
        editable(id);
        return db.run("delete from shifts where id=?", id);
    }
}
