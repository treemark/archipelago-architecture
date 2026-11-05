# docker-build-plugin

`archipelago.docker-image` Gradle plugin +
containerize the pacific-atoll dev proxy. Splits
"build a Docker image from a consumer module" out of
the deferred ECR/GHCR image-publish work in
[`dev-log/atoll/atoll-open-questions.md`](../atoll/atoll-open-questions.md) §11.

## Chronology

- `docker-image-plugin-plan.md` — plan-only session. Locked the design for `archipelago.docker-image` and its first consumer (`examples/pacific-atoll/dev-proxy`); implementation deferred to a future session.
- `docker-image-plugin-impl-scaffolding.md` — implementation session for the plugin code itself (Groovy files + build.gradle registration + README + compile verification); later trimmed to **build-only** ( task) per user direction. Consumer (dev-proxy) wiring deferred to the next session.
