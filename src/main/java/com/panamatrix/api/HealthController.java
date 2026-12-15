package com.panamatrix.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/** Returns the service liveness status at GET /api/health. */
@RestController
@RequestMapping("/api")
public class HealthController {

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "service", "PanamaMatrix Pricing Engine",
                "version", "0.1.0-SNAPSHOT",
                "timestamp", Instant.now().toString()
        );
    }
}
