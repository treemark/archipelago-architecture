# examples/pacific-atoll

The reference concrete **atoll**. A deployment unit that hosts one
or more islands behind a single master SPA and BFF. The atoll
pattern (vs. the island pattern) is documented in
[`documentation/architecture/fundamentals.md`](../../documentation/architecture/fundamentals.md)
§"Glossary".

## What pacific-atoll is

A minimal atoll shell: a master SPA (Vite + React 18) plus its
BFF (Spring Boot 3.4). The BFF is non-data-owning (no JPA, no
Flyway, no per-island DB schema) — it serves the shell chrome
(current user, shell alerts, the cross-island remote-discovery
endpoint) and proxies per-island APIs.

## Layout

```
examples/pacific-atoll/
├── README.md                       (this file)
├── build.gradle                    (id 'archipelago.island')
├── atoll-react-ui/                 (master SPA — id 'archipelago.react-container')
│   ├── README.md
│   ├── build.gradle
│   ├── package.json
│   ├── tsconfig.json
│   ├── vite.config.ts
│   ├── index.html
│   ├── pnpm-workspace.yaml
│   └── src/
│       ├── main.tsx                (Vite entry — one-line placeholder, see below)
│       └── api/generated/          (empty — Session 7 wires the spec consumer)
└── atoll-spring-service/           (atoll BFF — id 'archipelago.spring-service' + 'archipelago.spring-service-openapi')
    ├── README.md
    ├── build.gradle
    └── src/main/java/com/archipelago/pacific/atoll/example/
        └── PacificAtollExampleApplication.java
```

## Status

**Session 1 (skeleton) and Session 2
([`core/react/routing/`](../../dev-log/atoll/pacific-atoll-routing-session-2.md))
of
[`dev-log/atoll/pacific-atoll-example.md`](../../dev-log/atoll/pacific-atoll-example.md).** The
build wiring is in place; the SPA's `src/main.tsx` is a
one-line placeholder; the BFF has no controllers yet;
the framework-level routing chrome is in
`core/react/routing/`. Subsequent sessions layer on the
real concerns:

- ~~Session 2: `core/react/routing/` library~~ (landed)
- Session 3: SPA wraps the mount in a router outlet (consumes `core/react/routing`)
- Session 4: seashell-island mounts as the first hosted remote
- Session 5: `core/spring/atoll/` library
- Session 6: `core/react/atoll/` library
- Session 7: BFF consumes the BFF libraries
- Session 8: `core/spring/authentication` exposes `/api/auth/**`

## Running locally

```bash
# BFF — Tomcat on :8080
./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun

# SPA — Vite dev server on :5173 (proxies /api to the BFF on :8080)
./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmDev

# Full island build
./gradlew :examples:pacific-atoll:build
```

> **Note on port 8080.** If another island's BFF (e.g.
> seashell-island) is already running on 8080, `bootRun` will
> fail with `Web server failed to start. Port 8080 was already
> in use.` Either stop the other process or start pacific-atoll
> on a different port:
> `./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun --args='--server.port=8090'`.
> (Same env-var override pattern seashell-island uses.)

## Conventions

- **Module names keep the `atoll-` prefix.** The directory is
  `examples/pacific-atoll/`, but the submodules are
  `atoll-react-ui` and `atoll-spring-service` — pacific-atoll
  *is* the atoll, so `pacific-atoll-atoll-react-ui` would be
  silly. The Gradle includes are
  `examples:pacific-atoll:atoll-react-ui` /
  `examples:pacific-atoll:atoll-spring-service` (the island
  prefix in the Gradle path; the directory's own prefix in
  the file path).
- **Package naming.** The BFF main class is
  `com.archipelago.pacific.atoll.example.PacificAtollExampleApplication`.
  The `atoll` segment in the package signals "atoll-level BFF,
  not island BFF" — parallel to island BFFs at
  `com.archipelago.<island>.example.*`.
- **No `core/react/atoll/` deps yet.** Sessions 3-6
  introduce them (Session 3 consumes
  `core/react/routing/`, which has landed in
  Session 2; Session 6 introduces
  `core/react/atoll/`). Session 1 is just the build
  wiring.

## See also

- [`dev-log/atoll/pacific-atoll-example.md`](../../dev-log/atoll/pacific-atoll-example.md) — the master plan; this island implements its Follow-up Session 1.
- [`documentation/architecture/fundamentals.md`](../../documentation/architecture/fundamentals.md) §"Glossary" — the atoll/island/horizontal-concern definitions.
- [`examples/seashell-island/`](../seashell-island/) — the reference **island**; pacific-atoll hosts it as its first remote in Session 4.