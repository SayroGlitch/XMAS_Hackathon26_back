package com.volnet.backend.event;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import java.time.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class EventController {
    private final Responses responses;

    record EventDetails(
            Long id,
            Long orgId,
            String title,
            String description,
            String location,
            String imageUrl,
            String zone,
            java.time.Instant starts,
            java.time.Instant ends,
            java.time.Instant deadline,
            String visibility,
            String status,
            java.time.Instant createdAt,
            java.time.Instant updatedAt,
            boolean schedulePublished) {}

    record AssignedCoordinator(Long memberId, String displayName) {}

    record ShiftDetails(
            Long id,
            Long eventId,
            String code,
            String positionName,
            java.time.Instant starts,
            java.time.Instant ends,
            Long minimum,
            Long maximum) {}

    record AffectedVolunteer(Long id, String displayName) {}

    private final EventService service;

    @DeleteMapping("/events/{id}/coordinators/{memberId}")
    Api<Integer> detach(@PathVariable long id, @PathVariable long memberId) {
        return ok(service.detach(id, memberId));
    }

    @GetMapping("/public/events")
    Api<EventService.Page> browse(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long orgId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort) {
        return ok(service.browse(q, status, orgId, from, to, page, size, sort));
    }

    @GetMapping("/events")
    Api<EventService.Page> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long orgId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort) {
        return ok(service.search(q, status, orgId, from, to, page, size, sort));
    }

    @PostMapping("/events")
    Api<EventDetails> create(@Valid @RequestBody EventService.Event body) {
        return responses.one(service.create(body), EventDetails.class);
    }

    @GetMapping("/events/{id}")
    Api<EventDetails> get(@PathVariable long id) {
        return responses.one(service.get(id), EventDetails.class);
    }

    @GetMapping("/public/events/{id}")
    Api<EventService.PublicEvent> details(@PathVariable long id) {
        return ok(service.details(id));
    }

    @PatchMapping("/events/{id}")
    Api<EventDetails> edit(@PathVariable long id, @Valid @RequestBody EventService.Event body) {
        return responses.one(service.edit(id, body), EventDetails.class);
    }

    @DeleteMapping("/events/{id}")
    Api<EventDetails> archive(@PathVariable long id) {
        return responses.one(service.archive(id), EventDetails.class);
    }

    @PostMapping("/events/{id}/publish")
    Api<EventDetails> publish(@PathVariable long id) {
        return responses.one(service.publish(id), EventDetails.class);
    }

    @PostMapping("/events/{id}/cancel")
    Api<EventDetails> cancel(@PathVariable long id) {
        return responses.one(service.cancel(id), EventDetails.class);
    }

    @PostMapping("/events/{id}/start")
    Api<EventDetails> start(@PathVariable long id) {
        return responses.one(service.start(id), EventDetails.class);
    }

    @PostMapping("/events/{id}/complete")
    Api<EventDetails> complete(@PathVariable long id) {
        return responses.one(service.complete(id), EventDetails.class);
    }

    @GetMapping("/events/{id}/coordinators")
    Api<java.util.List<AssignedCoordinator>> coordinators(@PathVariable long id) {
        return responses.many(service.coordinators(id), AssignedCoordinator.class);
    }

    @PostMapping("/events/{id}/coordinators")
    Api<Long> coordinate(@PathVariable long id, @Valid @RequestBody EventService.Coordinator body) {
        return ok(service.coordinate(id, body));
    }

    @GetMapping("/events/{id}/shifts")
    Api<java.util.List<ShiftDetails>> shifts(@PathVariable long id) {
        return responses.many(service.shifts(id), ShiftDetails.class);
    }

    @PostMapping("/events/{id}/shifts")
    Api<Long> add(@PathVariable long id, @Valid @RequestBody EventService.Shift body) {
        return ok(service.add(id, body));
    }

    @GetMapping("/shifts/{id}")
    Api<ShiftDetails> shift(@PathVariable long id) {
        return responses.one(service.shift(id), ShiftDetails.class);
    }

    @GetMapping("/shifts/{id}/affected")
    Api<java.util.List<AffectedVolunteer>> affected(@PathVariable long id) {
        return responses.many(service.affected(id), AffectedVolunteer.class);
    }

    @PatchMapping("/shifts/{id}")
    Api<ShiftDetails> change(@PathVariable long id, @Valid @RequestBody EventService.Shift body) {
        return responses.one(service.change(id, body), ShiftDetails.class);
    }

    @DeleteMapping("/shifts/{id}")
    Api<Integer> remove(@PathVariable long id) {
        return ok(service.remove(id));
    }
}
