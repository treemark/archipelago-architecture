# examples/pacific-atoll/atoll-spring-service

The atoll host's BFF. Serves the master SPA's chrome endpoints
(current user, shell alerts, the cross-island remote-discovery
endpoint) and proxies per-island APIs.

**Sessions 1, 2, 3, and 6 status:** the BFF builds,
packages, and `bootRun` starts the embedded Tomcat on
**:8090** (one off seashell-island's 8080, so the two
can run side-by-side). No `@RestController` classes
exist yet — the BFF is the Spring Boot runtime
scaffolding only. Session 7 (BFF concretion) adds the
atoll-specific `MeController` placeholder and the
`/api/shell/remotes` BFF-mediated endpoint that the
host reads in production (per Q2 in
[`dev-log/atoll/atoll-open-questions.md`](../../../../dev-log/atoll/atoll-open-questions.md)).

## Application class

`com.archipelago.pacific.atoll.example.PacificAtollExampleApplication`
under `atoll-spring-service/src/main/java/`. The package
naming (`com.archipelago.pacific.atoll.example`) signals
"atoll-level BFF, not island BFF" — parallel to the
island BFFs at `com.archipelago.<island>.example.*` (e.g.
`com.archipelago.seashell.example.SeashellIslandExampleApplication`).

## Build wiring

- `archipelago.spring-service` — Java 21, Spring Boot 3.4,
  `bootJar` packaging. No JPA, no Flyway — pacific-atoll
  is non-data-owning.
- `archipelago.spring-service-openapi` — opt-in plugin;
  adds `spring-boot-starter-web` +
  `springdoc-openapi-starter-webmvc-ui` and registers a
  `generateOpenApi` task. Session 1 ships with zero
  controllers, so the generated `paths` block is empty —
  the documented baseline. Controllers land in Session 7.
- `api project(":core:spring:web")` — the framework's
  web conventions (CORS helper + openapi bean-shape
  holders used by the spec generator).

## Running

```bash
# BFF on :8090 (the static port for pacific-atoll —
# avoids 8080 collision with seashell-island's BFF)
./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun --args='--server.port=8090'

# Or use the IDEA run configuration
# (.run/PacificAtollAtollExampleApplication.run.xml) —
# the `--server.port=8090` PROGRAM_PARAMETERS is baked
# in, so click "Run" and the BFF starts on 8090
# without typing the override.

# Generate the OpenAPI spec without booting the app
./gradlew :examples:pacific-atoll:atoll-spring-service:generateOpenApi
```

## See also

- [`examples/pacific-atoll/README.md`](../README.md) — the atoll-level overview.
- [`dev-log/atoll/pacific-atoll-example.md`](../../../../dev-log/atoll/pacific-atoll-example.md) §"Follow-up session 1" — the master plan.