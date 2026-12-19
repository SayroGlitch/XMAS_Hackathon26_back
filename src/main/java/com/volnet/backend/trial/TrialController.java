package com.volnet.backend.trial;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class TrialController {
    private final Responses responses;

    record TrialTicket(Long trialId, String token) {}

    record TrialStatus(Long id, Long eventId, String status, java.time.Instant expiresAt) {}

    record TrialReview(
            Long id,
            String status,
            java.time.Instant expiresAt,
            String availability,
            String displayName) {}

    private final TrialService service;

    @PostMapping("/public/events/{id}/trial-requests")
    Api<TrialTicket> request(@PathVariable long id, @Valid @RequestBody TrialService.Trial body) {
        return responses.one(service.request(id, body), TrialTicket.class);
    }

    @PostMapping("/public/trial-requests/track")
    Api<TrialStatus> track(@Valid @RequestBody TrialService.Tracking body) {
        return responses.one(service.track(body), TrialStatus.class);
    }

    @GetMapping("/events/{id}/trial-requests")
    Api<java.util.List<TrialReview>> list(@PathVariable long id) {
        return responses.many(service.list(id), TrialReview.class);
    }

    @PostMapping("/trial-requests/{id}/approve")
    Api<Long> approve(@PathVariable long id) {
        return ok(service.approve(id));
    }

    @PostMapping("/trial-requests/{id}/reject")
    Api<Integer> reject(@PathVariable long id) {
        return ok(service.reject(id));
    }

    @PostMapping("/trial-accounts/{id}/validate")
    Api<Integer> validate(@PathVariable long id) {
        return ok(service.validate(id));
    }

    @DeleteMapping("/trial-accounts/{id}")
    Api<Integer> delete(@PathVariable long id) {
        return ok(service.delete(id));
    }

    @GetMapping("/me/trial")
    Api<TrialStatus> mine() {
        return responses.one(service.mine(), TrialStatus.class);
    }
}
