package com.volnet.backend.csvimport;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class ImportController {
    private final Responses responses;

    record ImportEntry(Long rowNumber, Long profileId, String issue, String original) {}

    private final ImportService service;

    @PostMapping(value = "/events/{id}/imports/preview", consumes = "multipart/form-data")
    Api<ImportService.Summary> preview(
            @PathVariable long id,
            @RequestParam org.springframework.web.multipart.MultipartFile file) {
        return ok(service.preview(id, file));
    }

    @PostMapping(value = "/events/{id}/imports", consumes = "multipart/form-data")
    Api<ImportService.Summary> confirm(
            @PathVariable long id,
            @RequestParam org.springframework.web.multipart.MultipartFile file) {
        return ok(service.confirm(id, file));
    }

    @GetMapping("/imports/{id}/report")
    Api<java.util.List<ImportEntry>> report(@PathVariable long id) {
        return responses.many(service.report(id), ImportEntry.class);
    }
}
