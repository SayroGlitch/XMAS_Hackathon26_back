package com.volnet.backend.application;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class ParticipationController {
    private final Responses responses;

    record Applicant(
            Long id,
            Long eventId,
            Long profileId,
            String preference,
            String status,
            String displayName,
            java.time.Instant starts,
            java.time.Instant ends) {}

    record MyApplication(
            Long id,
            Long eventId,
            Long profileId,
            String preference,
            String status,
            String original,
            java.time.Instant starts,
            java.time.Instant ends) {}

    record Invitation(Long id, Long eventId, Long profileId, String status) {}

    private final ParticipationService service;

    @PostMapping("/events/{id}/applications")
    Api<Long> apply(
            @PathVariable long id, @Valid @RequestBody ParticipationService.Availability body) {
        return ok(service.apply(id, body));
    }

    @GetMapping("/events/{id}/applications")
    Api<java.util.List<Applicant>> applications(@PathVariable long id) {
        return responses.many(service.applications(id), Applicant.class);
    }

    @GetMapping("/me/applications")
    Api<java.util.List<MyApplication>> mine() {
        return responses.many(service.mine(), MyApplication.class);
    }

    @PostMapping("/applications/{id}/approve")
    Api<Integer> approve(@PathVariable long id) {
        return ok(service.approve(id));
    }

    @PostMapping("/applications/{id}/reject")
    Api<Integer> reject(@PathVariable long id) {
        return ok(service.reject(id));
    }

    @PostMapping("/applications/{id}/waitlist")
    Api<Integer> waitlist(@PathVariable long id) {
        return ok(service.waitlist(id));
    }

    @PostMapping("/applications/{id}/withdraw")
    Api<Integer> withdraw(
            @PathVariable long id, @Valid @RequestBody ParticipationService.Reason body) {
        return ok(service.withdraw(id, body));
    }

    @PutMapping("/applications/{id}/availability")
    Api<Integer> update(
            @PathVariable long id, @Valid @RequestBody ParticipationService.Availability body) {
        return ok(service.update(id, body));
    }

    @PostMapping("/events/{id}/invitations")
    Api<Long> invite(@PathVariable long id, @Valid @RequestBody ParticipationService.Invite body) {
        return ok(service.invite(id, body));
    }

    @GetMapping("/me/invitations")
    Api<java.util.List<Invitation>> invitations() {
        return responses.many(service.invitations(), Invitation.class);
    }

    @PostMapping("/invitations/{id}/accept")
    Api<Long> accept(
            @PathVariable long id, @Valid @RequestBody ParticipationService.Availability body) {
        return responses.one(service.accept(id, body), Long.class);
    }

    @PostMapping("/invitations/{id}/decline")
    Api<Boolean> decline(@PathVariable long id) {
        return responses.one(service.decline(id), Boolean.class);
    }
}
