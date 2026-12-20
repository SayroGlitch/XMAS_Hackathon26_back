package com.volnet.backend.config;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.LivenessState;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class LivenessController {
    private final ApplicationAvailability availability;

    @GetMapping("/")
    Map<String, String> preview() {
        return Map.of("application", "Volnet Backend", "status", "Running");
    }

    @GetMapping("/livez")
    ResponseEntity<Map<String, String>> liveness() {
        boolean live = availability.getLivenessState() == LivenessState.CORRECT;
        return ResponseEntity.status(live ? 200 : 503).body(Map.of("status", live ? "UP" : "DOWN"));
    }
}
