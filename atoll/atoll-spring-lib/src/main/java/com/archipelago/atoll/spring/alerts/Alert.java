package com.archipelago.atoll.spring.alerts;

import java.time.Instant;

public record Alert(
        String id,
        AlertSeverity severity,
        String message,
        Instant raisedAt
) {
}
