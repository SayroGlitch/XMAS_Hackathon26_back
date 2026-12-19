package com.volnet.backend.organization;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class OrganizationController {
    private final Responses responses;

    record MyOrganization(
            Long id,
            String name,
            Long lateHours,
            Long membershipId,
            String roleName,
            Long chances,
            boolean banned) {}

    record OrganizationDetails(Long id, String name, Long lateHours) {}

    record MemberDetails(
            Long id,
            Long orgId,
            Long userId,
            String roleName,
            Long chances,
            boolean banned,
            String displayName,
            Long profileId) {}

    record OrganizationTotals(Long events, Long volunteers) {}

    private final OrganizationService service;

    @PatchMapping("/volunteers/{id}")
    Api<Integer> update(
            @PathVariable long id, @Valid @RequestBody OrganizationService.Profile body) {
        return ok(service.update(id, body));
    }

    @PutMapping("/applications/{id}/imported-availability")
    Api<Integer> clarify(
            @PathVariable long id,
            @Valid @RequestBody
                    com.volnet.backend.application.ParticipationService.Availability body) {
        return ok(service.clarify(id, body));
    }

    @GetMapping("/organizations")
    Api<java.util.List<MyOrganization>> mine() {
        return responses.many(service.mine(), MyOrganization.class);
    }

    @PostMapping("/organizations")
    Api<Long> create(@Valid @RequestBody OrganizationService.Organization body) {
        return ok(service.create(body));
    }

    @GetMapping("/organizations/{id}")
    Api<OrganizationDetails> get(@PathVariable long id) {
        return responses.one(service.get(id), OrganizationDetails.class);
    }

    @PatchMapping("/organizations/{id}")
    Api<OrganizationDetails> edit(
            @PathVariable long id, @Valid @RequestBody OrganizationService.Organization body) {
        return responses.one(service.edit(id, body), OrganizationDetails.class);
    }

    @GetMapping("/organizations/{id}/members")
    Api<java.util.List<MemberDetails>> members(@PathVariable long id) {
        return responses.many(service.members(id), MemberDetails.class);
    }

    @PostMapping("/organizations/{id}/members")
    Api<Long> add(@PathVariable long id, @Valid @RequestBody OrganizationService.Member body) {
        return ok(service.add(id, body));
    }

    @GetMapping("/organizations/{id}/volunteers")
    Api<java.util.List<OrganizationService.OrganizerProfile>> profiles(@PathVariable long id) {
        return responses.many(service.profiles(id), OrganizationService.OrganizerProfile.class);
    }

    @GetMapping("/events/{id}/volunteers")
    Api<java.util.List<OrganizationService.CoordinatorProfile>> team(@PathVariable long id) {
        return responses.many(service.team(id), OrganizationService.CoordinatorProfile.class);
    }

    @GetMapping("/organizations/{id}/statistics")
    Api<OrganizationTotals> stats(@PathVariable long id) {
        return responses.one(service.stats(id), OrganizationTotals.class);
    }
}
