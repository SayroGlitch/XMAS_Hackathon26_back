package com.volnet.backend.attendance;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.util.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class AttendanceController {
    private final Responses responses;

    record AttendanceEntry(
            Long id,
            Long assignmentId,
            String status,
            java.time.Instant checkIn,
            java.time.Instant checkOut,
            Long workedMinutes) {}

    record AttendanceReport(
            Long id,
            Long assignmentId,
            String status,
            java.time.Instant checkIn,
            java.time.Instant checkOut,
            Long workedMinutes,
            String code,
            String displayName) {}

    record MyAttendance(
            Long id,
            Long assignmentId,
            String status,
            java.time.Instant checkIn,
            java.time.Instant checkOut,
            Long workedMinutes,
            String code,
            Long eventId) {}

    record AttendanceTotals(Long assignments, Long completed, Long workedMinutes) {}

    private final AttendanceService service;

    @PutMapping("/assignments/{id}/attendance")
    Api<AttendanceEntry> correct(
            @PathVariable long id, @Valid @RequestBody AttendanceService.Correction body) {
        return responses.one(service.correct(id, body), AttendanceEntry.class);
    }

    @PostMapping("/assignments/{id}/check-in")
    Api<AttendanceEntry> arrive(@PathVariable long id, @RequestParam(required = false) Instant at) {
        return responses.one(service.arrive(id, at), AttendanceEntry.class);
    }

    @PostMapping("/assignments/{id}/check-out")
    Api<AttendanceEntry> leave(@PathVariable long id, @RequestParam(required = false) Instant at) {
        return responses.one(service.leave(id, at), AttendanceEntry.class);
    }

    @GetMapping("/events/{id}/attendance")
    Api<java.util.List<AttendanceReport>> event(@PathVariable long id) {
        return responses.many(service.event(id), AttendanceReport.class);
    }

    @GetMapping("/events/{id}/reports/attendance")
    Api<java.util.List<AttendanceReport>> report(@PathVariable long id) {
        return responses.many(service.report(id), AttendanceReport.class);
    }

    @GetMapping("/events/{id}/statistics")
    Api<AttendanceTotals> stats(@PathVariable long id) {
        return responses.one(service.stats(id), AttendanceTotals.class);
    }

    @GetMapping("/me/attendance")
    Api<java.util.List<MyAttendance>> mine() {
        return responses.many(service.mine(), MyAttendance.class);
    }

    @GetMapping("/public/events/{id}/schedule")
    Api<List<AttendanceService.PublicShift>> schedule(@PathVariable long id) {
        return ok(service.schedule(id));
    }

    @PutMapping("/assignments/{id}/rating")
    Api<Integer> rate(@PathVariable long id, @Valid @RequestBody AttendanceService.Rating body) {
        return ok(service.rate(id, body));
    }

    @PostMapping("/events/{id}/feedback")
    Api<Long> feedback(@PathVariable long id, @Valid @RequestBody AttendanceService.Feedback body) {
        return ok(service.feedback(id, body));
    }
}
