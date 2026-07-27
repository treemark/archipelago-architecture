package com.archipelago.atoll.service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Atoll shell BFF. Exposes only frame-chrome concerns:
 * current user, permissions, alerts, branding.
 * Per docs/architecture/fundamentals.md this is a framework reference
 * implementation; production shared infrastructure belongs in consumer repos.
 */
@SpringBootApplication
public class AtollServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AtollServiceApplication.class, args);
    }
}
