package com.volnet.backend.penalty;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class StandingController {
    private final Responses responses;

    record Penalty(
            Long id, Long memberId, String incident, String reason, boolean active, Long orgId) {}

    record Reward(Long id, Long profileId, Long orgId, String badge) {}

    record MyRating(Long id, Long assignmentId, Long orgId, Long score) {}

    record Notice(
            Long id, Long userId, String message, boolean seen, java.time.Instant createdAt) {}

    private final StandingService service;

    @GetMapping("/me/penalties")
    Api<java.util.List<Penalty>> mine() {
        return responses.many(service.mine(), Penalty.class);
    }

    @PostMapping("/memberships/{id}/penalties")
    Api<Boolean> penalize(
            @PathVariable long id, @Valid @RequestBody StandingService.Incident body) {
        return ok(service.penalize(id, body));
    }

    @PostMapping("/memberships/{id}/reset-penalties")
    Api<Integer> reset(@PathVariable long id) {
        return ok(service.reset(id));
    }

    @PostMapping("/memberships/{id}/ban")
    Api<Integer> ban(@PathVariable long id) {
        return ok(service.ban(id));
    }

    @PostMapping("/memberships/{id}/unban")
    Api<Integer> unban(@PathVariable long id) {
        return ok(service.unban(id));
    }

    @PatchMapping("/memberships/{id}/chances")
    Api<Integer> chances(@PathVariable long id, @Valid @RequestBody StandingService.Chances body) {
        return ok(service.chances(id, body));
    }

    @DeleteMapping("/penalties/{id}")
    Api<Integer> reverse(@PathVariable long id) {
        return ok(service.reverse(id));
    }

    @GetMapping("/me/rewards")
    Api<java.util.List<Reward>> rewards() {
        return responses.many(service.rewards(), Reward.class);
    }

    @GetMapping("/me/ratings")
    Api<java.util.List<MyRating>> ratings() {
        return responses.many(service.ratings(), MyRating.class);
    }

    @GetMapping("/me/statistics")
    Api<List<StandingService.Statistics>> stats() {
        return ok(service.stats());
    }

    @GetMapping("/me/notifications")
    Api<java.util.List<Notice>> notifications() {
        return responses.many(service.notifications(), Notice.class);
    }

    @PatchMapping("/me/notifications/{id}/read")
    Api<Integer> mark(@PathVariable long id) {
        return ok(service.mark(id));
    }

    @PatchMapping("/me/notifications/read-all")
    Api<Integer> all() {
        return ok(service.all());
    }
}
