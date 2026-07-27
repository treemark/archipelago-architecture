package com.archipelago.atoll.service.alerts;

import com.archipelago.atoll.spring.alerts.Alert;
import com.archipelago.atoll.spring.alerts.AlertSeverity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Returns system-wide alerts for display in the shell frame chrome.
 */
@RestController
@RequestMapping("/api/shell/alerts")
public class AlertsController {

    @GetMapping
    public List<Alert> activeAlerts() {
        return List.of();
    }

    @SuppressWarnings("unused") // sample DTO construction
    private static Alert placeholder() {
        return new Alert("a1", AlertSeverity.INFO, "Atoll online", Instant.now());
    }
}
