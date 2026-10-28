package com.archipelago.pacific.atoll.example;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Pacific-atoll's shell BFF. The atoll host's backend; serves
 * the chrome that the master SPA renders (current user, shell
 * alerts, etc.) and proxies per-island APIs.
 *
 * <p>Session 1 (skeleton) ships this class only — no
 * controllers yet. Session 7 (BFF concretion) adds the
 * atoll-specific {@code MeController} placeholder and the
 * BFF-mediated {@code /api/shell/remotes} endpoint that the
 * host reads in production (per Q2 in
 * {@code dev-log/atoll/atoll-open-questions.md}).
 *
 * <p>The atoll-vs-island framing: this is an atoll-level BFF
 * (sits at the deployment-unit boundary, not inside a single
 * island). Package naming reflects that —
 * {@code com.archipelago.pacific.atoll.example} — parallel to
 * the island BFFs at {@code com.archipelago.<island>.example}.
 */
@SpringBootApplication(scanBasePackages = {"com.archipelago.core", "com.archipelago.pacific.atoll"})
public class PacificAtollExampleApplication {

    public static void main(String[] args) {
        SpringApplication.run(PacificAtollExampleApplication.class, args);
    }
}