package com.volnet.backend.request;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class ChangeController {
    private final Responses responses;

    record RequestSummary(Long id, Long eventId, String kind, String status) {}

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    record RequestDetails(
            Long id,
            Long eventId,
            Long userId,
            String kind,
            String reason,
            Long assignmentId,
            Long otherId,
            Long candidateId,
            String status) {}

    private final ChangeService service;

    @PostMapping("/requests")
    Api<Long> create(@Valid @RequestBody ChangeService.Change body) {
        return ok(service.create(body));
    }

    @GetMapping("/requests")
    Api<java.util.List<RequestSummary>> list(@RequestParam(required = false) Long eventId) {
        return responses.many(service.list(eventId), RequestSummary.class);
    }

    @GetMapping("/requests/{id}")
    Api<RequestDetails> get(@PathVariable long id) {
        return responses.one(service.get(id), RequestDetails.class);
    }

    @PostMapping("/requests/{id}/confirm")
    Api<Integer> confirm(@PathVariable long id) {
        return ok(service.confirm(id));
    }

    @PostMapping("/requests/{id}/decision")
    Api<Integer> decide(@PathVariable long id, @Valid @RequestBody ChangeService.Decision body) {
        return ok(service.decide(id, body));
    }

    @PostMapping("/requests/{id}/cancel")
    Api<Integer> cancel(@PathVariable long id) {
        return ok(service.cancel(id));
    }
}
