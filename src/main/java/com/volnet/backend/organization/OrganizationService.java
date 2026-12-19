package com.volnet.backend.organization;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.constraints.*;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
@RequiredArgsConstructor
public class OrganizationService {
    private final Db db;
    private final com.volnet.backend.membership.Access access;
    private final com.volnet.backend.application.ParticipationService participation;

    @io.swagger.v3.oas.annotations.media.Schema(name = "VolunteerProfileUpdate")
    record Profile(@NotBlank @Size(max = 120) String displayName, @NotNull Boolean active) {}

    public int update(long id, Profile b) {
        db.lock();
        var p = db.one("select orgId from volunteer_profiles where id=?", id);
        access.owner(p.num("orgId"));
        db.audit("PROFILE", id);
        return db.run(
                "update volunteer_profiles set displayName=?,active=? where id=?",
                b.displayName,
                b.active,
                id);
    }

    public int clarify(
            long id, com.volnet.backend.application.ParticipationService.Availability b) {
        return participation.clarify(id, b);
    }

    record Organization(
            @NotBlank @Size(max = 150) String name, @Min(0) @Max(720) Integer lateHours) {}

    enum Role {
        VOLUNTEER,
        COORDINATOR,
        ORGANIZER
    }

    record Member(@Positive long userId, @NotNull Role role) {}

    record OrganizerProfile(
            long id, String displayName, String email, String phone, Integer age, String notes) {}

    record CoordinatorProfile(long id, String displayName) {}

    public Object mine() {
        return db.list(
                "select o.*,m.id membershipId,m.roleName,m.chances,m.banned from organizations o"
                        + " join memberships m on m.orgId=o.id where m.userId=?",
                db.me());
    }

    public long create(Organization b) {
        access.regular();
        long id =
                db.insert(
                        "insert into organizations(name,lateHours) values(?,?)",
                        b.name,
                        b.lateHours == null ? 72 : b.lateHours);
        access.enroll(id, db.me(), "ORGANIZER");
        return id;
    }

    public Object get(long id) {
        access.member(id);
        return db.one("select * from organizations where id=?", id);
    }

    public Object edit(long id, Organization b) {
        access.owner(id);
        db.run(
                "update organizations set name=?,lateHours=coalesce(?,lateHours) where id=?",
                b.name,
                b.lateHours,
                id);
        return get(id);
    }

    public Object members(long id) {
        access.owner(id);
        return db.list(
                "select m.*,u.displayName,p.id profileId from memberships m join users u on"
                    + " u.id=m.userId join volunteer_profiles p on p.memberId=m.id where m.orgId=?",
                id);
    }

    public long add(long id, Member b) {
        db.lock();
        access.owner(id);
        return access.enroll(id, b.userId, b.role.name());
    }

    public Object profiles(long id) {
        access.owner(id);
        return db
                .list(
                        "select p.id,p.displayName,coalesce(p.email,u.email)"
                            + " email,p.phone,p.age,p.notes from volunteer_profiles p left join"
                            + " memberships m on m.id=p.memberId left join users u on u.id=m.userId"
                            + " where p.orgId=?",
                        id)
                .stream()
                .map(
                        r ->
                                new OrganizerProfile(
                                        r.id(),
                                        r.str("displayName"),
                                        r.str("email"),
                                        r.str("phone"),
                                        (Integer) r.get("age"),
                                        r.str("notes")))
                .toList();
    }

    public Object team(long id) {
        access.staff(id, false);
        return db
                .list(
                        "select p.id,p.displayName from volunteer_profiles p join applications a on"
                                + " a.profileId=p.id where a.eventId=?",
                        id)
                .stream()
                .map(r -> new CoordinatorProfile(r.id(), r.str("displayName")))
                .toList();
    }

    public Object stats(long id) {
        access.owner(id);
        return db.one(
                "select count(*) events,(select count(*) from volunteer_profiles where orgId=?)"
                        + " volunteers from events where orgId=?",
                id,
                id);
    }
}
