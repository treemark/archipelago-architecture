# docker-build-plugin

`archipelago.docker-image` Gradle plugin +
containerize the pacific-atoll dev proxy. Splits
"build a Docker image from a consumer module" out of
the deferred ECR/GHCR image-publish work in
[`dev-log/atoll/atoll-open-questions.md`](../atoll/atoll-open-questions.md) §11.

## Chronology

- `docker-image-plugin-plan.md` — plan-only session. Locked the design for `archipelago.docker-image` and its first consumer (`examples/pacific-atoll/dev-proxy`); implementation deferred to a future session.
- `docker-image-plugin-impl-scaffolding.md` — implementation session for the plugin code itself (Groovy files + build.gradle registration + README + compile verification); later trimmed to **build-only** ( task) per user direction. Consumer (dev-proxy) wiring deferred to the next session.

- `docker-image-plugin-dev-proxy-wiring.md` — dev-proxy consumer wiring session. Adds `:examples:pacific-atoll:dev-proxy` Gradle subproject + Dockerfile + paths-docker.local + docker-compose.yaml + runDevProxy / stopDevProxy tasks that wrap `docker compose up -d` / `down`. Honours the same `-Parchipelago.docker.skip=true` contract as the plugin. Built on the build-only plugin revision. README sweep across `examples/pacific-atoll/dev-proxy/README.md` + `examples/pacific-atoll/README.md` deferred to a follow-up session.

- `docker-image-plugin-assemble-wiring.md` — assemble-binding revision to the build-only plugin. `dockerBuildImage` now fires automatically when `./gradlew assemble` runs (root or consumer); the plugin registers a local empty `assemble` if the consumer has none, reuses an existing one if it does. Mirrors the `existing-clean-register-fallback` pattern in `ReactContainerPlugin.groovy` (which cannot apply `base` either, for the same reason).
- **macOS Docker Desktop patch** (follow-up, appended to `docker-image-plugin-dev-proxy-wiring.md`): on Docker Desktop for macOS the original `network_mode: host` only shares the Docker VM's loopback, not the macOS host's — so the container was up but `https://dev.archipelago-architecture.com:8443/` returned connection-refused. Dropped `network_mode: host`; added loopback-only `127.0.0.1:8443:8443` port-map + `host.docker.internal:host-gateway` `extra_hosts`; nginx.conf's four `proxy_pass` directives now target `host.docker.internal:N` instead of `localhost:N`. Verified end-to-end (atoll SPA, `/api/atoll/remotes`, `/seashell/`, `/api/atoll/config` all return 200). README sweep + Step 2 still deferred.
