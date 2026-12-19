package com.volnet.backend.scheduling;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class ScheduleController {
    private final Responses responses;

    record AssignedShift(
            Long id,
            Long shiftId,
            Long profileId,
            boolean locked,
            boolean active,
            String code,
            String displayName) {}

    record PersonalShift(
            Long id,
            Long shiftId,
            Long eventId,
            String code,
            String positionName,
            java.time.Instant starts,
            java.time.Instant ends,
            String title,
            String zone) {}

    private final ScheduleService service;

    @PostMapping("/events/{id}/assignments/generate")
    Api<ScheduleService.Preview> generate(@PathVariable long id) {
        return ok(service.generate(id));
    }

    @GetMapping("/events/{id}/assignments")
    Api<java.util.List<AssignedShift>> assignments(@PathVariable long id) {
        return responses.many(service.assignments(id), AssignedShift.class);
    }

    @PostMapping("/events/{id}/assignments")
    Api<Long> assign(@PathVariable long id, @Valid @RequestBody ScheduleService.Assignment body) {
        return ok(service.assign(id, body));
    }

    @GetMapping("/events/{id}/coverage")
    Api<Planner.Plan> coverage(@PathVariable long id) {
        return ok(service.coverage(id));
    }

    @GetMapping("/events/{id}/reports/coverage")
    Api<Planner.Plan> report(@PathVariable long id) {
        return ok(service.report(id));
    }

    @PostMapping("/events/{id}/schedule/confirm")
    Api<Planner.Plan> confirm(
            @PathVariable long id, @Valid @RequestBody ScheduleService.Version body) {
        return ok(service.confirm(id, body));
    }

    @PostMapping("/events/{id}/schedule/publish")
    Api<Long> publish(@PathVariable long id) {
        return ok(service.publish(id));
    }

    @PatchMapping("/assignments/{id}")
    Api<Long> replace(@PathVariable long id, @Valid @RequestBody ScheduleService.Assignment body) {
        return ok(service.replace(id, body));
    }

    @DeleteMapping("/assignments/{id}")
    Api<Boolean> remove(@PathVariable long id) {
        return ok(service.remove(id));
    }

    @PostMapping("/assignments/{id}/lock")
    Api<Integer> lock(@PathVariable long id) {
        return ok(service.lock(id));
    }

    @PostMapping("/assignments/{id}/unlock")
    Api<Integer> unlock(@PathVariable long id) {
        return ok(service.unlock(id));
    }

    @GetMapping("/shifts/{id}/candidates")
    Api<java.util.List<Long>> candidates(@PathVariable long id) {
        return responses.many(service.candidates(id), Long.class);
    }

    @GetMapping("/me/assignments")
    Api<java.util.List<PersonalShift>> mine() {
        return responses.many(service.mine(), PersonalShift.class);
    }

    @GetMapping("/me/calendar")
    Api<java.util.List<PersonalShift>> calendar() {
        return responses.many(service.calendar(), PersonalShift.class);
    }
}
