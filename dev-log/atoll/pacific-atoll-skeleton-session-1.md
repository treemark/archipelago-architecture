# Pacific-atoll skeleton — Session 1 (Executed 2026-10-07)

## Summary

Session 1 of
[`dev-log/atoll/pacific-atoll-example.md`](pacific-atoll-example.md)
lands the `examples/pacific-atoll/` directory skeleton: the
island aggregator + `atoll-react-ui/` (master SPA) +
`atoll-spring-service/` (atoll BFF). All three are wired
into `settings.gradle`. The whole island builds end-to-end
and the BFF boots the full Spring Boot runtime
(`Started PacificAtollExampleApplication in 1.055 seconds`).

**Per user direction, the `ScaffoldIslandPlugin` was NOT
used.** A manual scaffold gives the team a clean baseline
to evolve once we have a better handle on what the atoll
actually needs; the plugin's outputs have several deltas
(root-level scaffolding, `${islandName}-` module naming,
dead `webpack-shared-config` import in `vite.config.ts`,
`react: workspace:*` in `package.json`) that would have
required hand-patching anyway, and the team agreed the
manual baseline is the right starting point. The plugin
path is open as a follow-up — its maturity improves once
pacific-atoll's needs are clearer (Session 2's
`core/react/routing` library may push the plugin in a
different direction than what seashell-island uses today).

The skeleton is intentionally **small**: no controllers,
no router, no federation chrome, no `core/react/atoll/`
deps. Each of those concerns is the named follow-up
session in the plan.

## What landed

### Files created (under `examples/pacific-atoll/`)

| File | Purpose |
|------|---------|
| `build.gradle` | `id 'archipelago.island'` — the island aggregator. |
| `README.md` | Atoll-level overview, layout, status, run instructions. |
| `atoll-react-ui/build.gradle` | `id 'archipelago.react-container'`. `pnpmInstall { ignoreExitValue = true }` for pnpm 9.5's `[ERR_PNPM_IGNORED_BUILDS]`. |
| `atoll-react-ui/package.json` | Hand-written. `react` / `react-dom` / `vite` / `typescript` / `@vitejs/plugin-react` / `@types/react*` — all versioned (no `workspace:*`). No `@archipelago/core-react-lib` (Sessions 2/6 add it). |
| `atoll-react-ui/tsconfig.json` | Vite + React 18 tsconfig, mirroring seashell-island. |
| `atoll-react-ui/vite.config.ts` | Vite + React plugin + `/api` proxy to BFF on :8080. **No federation chrome yet** (Sessions 5/6). |
| `atoll-react-ui/index.html` | Vite default mount, title "archipelago — pacific-atoll". |
| `atoll-react-ui/pnpm-workspace.yaml` | `onlyBuiltDependencies: [esbuild, vite]` allow-list (pnpm 11+ convention). |
| `atoll-react-ui/.gitignore` | `node_modules`, `dist`, generated-client placeholder. |
| `atoll-react-ui/src/main.tsx` | One-line `createRoot` mount of a `<p>` placeholder. |
| `atoll-react-ui/src/api/generated/.gitkeep` | Placeholder for the future generated client. |
| `atoll-spring-service/build.gradle` | `archipelago.spring-service` + `archipelago.spring-service-openapi`. Depends on `:core:spring:web`. No JPA, no Flyway. |
| `atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/PacificAtollExampleApplication.java` | The BFF's `@SpringBootApplication` main class. |
| `atoll-spring-service/src/main/resources/.gitkeep` | Tracks the empty resources dir. |
| `atoll-react-ui/README.md` | SPA-level doc. |
| `atoll-spring-service/README.md` | BFF-level doc. |

### Files modified

- `settings.gradle` — dropped the commented `atoll:` block (pre-terminology-shift `atoll/atoll-*` lines that no longer match any directory); added the three `examples:pacific-atoll:*` includes.
- `dev-log/atoll/pacific-atol-example.md` → `dev-log/atoll/pacific-atoll-example.md` (typo fix: missing second "l"; `git mv`).


### Files NOT modified (deferred per the plan)

- `README.md` (repo root) — still has the "atoll/ at the repo root" wording with `[pending Session 3]` notes. Plan defers the doc-wide update to a later session.
- `documentation/modules/README.md`, `documentation/architecture/fundamentals.md`, `documentation/architecture/patterns.md`, `documentation/architecture/archipelago-frontend-architecture.md` — same.
- `dev-log/atoll/atoll-pacific-atoll-restructure-plan.md` — pre-v3 stub, fully superseded by `pacific-atoll-example.md` and this dev-log. Not deleted in Session 1 because the prior chain's Session 3 history is still cited from `dev-log/atoll/README.md`'s chronology; deferred to a future cleanup session.

## Verification (all green)

```text
$ ./gradlew :examples:pacific-atoll:atoll-spring-service:compileJava
BUILD SUCCESSFUL in 2s

$ ./gradlew :examples:pacific-atoll:atoll-spring-service:assemble
... bootJar packaged. OpenAPI generator ran and produced
    examples/pacific-atoll/atoll-spring-service/build/openapi/openapi.{json,yaml}
    with an empty `paths` block (the documented baseline: zero controllers).
BUILD SUCCESSFUL in 4s

$ ./gradlew :examples:pacific-atoll:atoll-react-ui:assemble
... pnpm install resolved 68 packages. ERR_PNPM_IGNORED_BUILDS warned
    for esbuild@0.21.5; ignoreExitValue = true. tsc compiled the skeleton.
BUILD SUCCESSFUL in 23s

$ ./gradlew :examples:pacific-atoll:build
BUILD SUCCESSFUL in 3s

$ ./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun
... Tomcat started on port 8080 (http) with context path '/'
... Started PacificAtollExampleApplication in 1.055 seconds
```

(The first `bootRun` failed with `Port 8080 was already in use` —
another dev process was holding the port. The skeleton is
correct; the port collision is environmental.)

## Decisions made on the fly

Five decisions, all documented inline in the affected files
and flagged to the user. Abridged here for cross-session
reference:

1. **`PacificAtollExampleApplication` under `com.archipelago.pacific.atoll.example`.** The `atoll` segment in the package signals "atoll-level BFF, not island BFF" — parallel to island BFFs at `com.archipelago.<island>.example.*`. The plan didn't dictate the package; this is the cleanest parallel to seashell-island.
2. **Module names `atoll-spring-service` and `atoll-react-ui`** (not `pacific-atoll-spring-service` / `pacific-atoll-react-ui`). The plan's Follow-up Session 1 names them this way implicitly; the `ScaffoldIslandPlugin`'s default would be the `pacific-atoll-*` shape, but pacific-atoll *is* the atoll — `pacific-atoll-atoll-react-ui` would be silly. The Gradle include path is `examples:pacific-atoll:atoll-{react-ui,spring-service}` (the island prefix in the Gradle path; the directory's own prefix in the file path).
3. **No `application.yml`.** Spring Boot defaults fill `spring.application.name` from the artifact name; `bootRun` confirmed the BFF boots cleanly with the default profile. A real `application.yml` lands when there's something to configure (Session 7).
4. **`react-typescript-client` plugin NOT applied.** Session 7 (BFF concretion) is where it lands. The spec has zero `paths` until then, so the generator would be a no-op anyway.
5. **`pnpm-workspace.yaml` uses `onlyBuiltDependencies`** (pnpm 11+ convention). Mirrors seashell-island. The `ERR_PNPM_IGNORED_BUILDS` warning still fires on pnpm 9.5; the `pnpmInstall.ignoreExitValue = true` lets it through.

## What this session did NOT do

- No `core/react/routing/` library (Session 2).
- No `core/react/atoll/` library (Session 6).
- No `core/spring/atoll/` library (Session 5).
- No `core/spring/authentication` extension (Session 8).
- No routing/federation in pacific-atoll's SPA (Sessions 3, 4).
- No BFF library wiring (Session 7).
- No updates to `README.md` (repo root), `documentation/modules/README.md`, `documentation/architecture/*.md` — those are explicit deferred items in the plan.
- No `docker-compose.yaml` — pacific-atoll is non-data-owning (no DB), so no compose stack.
- No `AGENTS.md` modification — the working-tree change to that file is a pre-existing user edit (the rule around "stop and update the dev-log between each step" was strengthened mid-session); this Session 1 dev-log honors the new wording retroactively.
- No `ScaffoldIslandPlugin` use — per user direction.

## Recommended next steps

1. **Session 2 — `core/react/routing/` library.** The cross-cutting router integration: the `RouteRegistry` *interface*, the mountable shell, `<Outlet />` + `<NavLink />` patterns. Generic; not atoll-specific. This is the natural next step because Session 3 (SPA concretion) consumes the library.
2. **Revisit the `ScaffoldIslandPlugin` deferred decision.** Once Session 2's library contract stabilizes, decide whether the plugin should grow a "host" module type (vs. the current "remote" assumption). The plugin's `react-ui` shape hard-codes MF remote wiring; pacific-atoll's "host" use case may need a different convention.
3. **Update the framework docs** (`README.md`, `documentation/modules/README.md`, `documentation/architecture/*.md`). These still describe the pre-Session-1 state. The plan defers them to a later session but they will rot visibly now that pacific-atoll exists.
4. **Re-run the build-plugin's test suite.** The new plugin wiring on pacific-atoll's BFF (controllerPackages scan, generateOpenApi child-JVM boot) is exercised by seashell-island's IT, but the pacific-atoll module path is new — `ConsumerClosureWalkerTest` (which scans `examples/` for `@RestController` classes) should be reviewed to make sure it still finds the example classes it expects, and to consider whether pacific-atoll needs to be added to its scan list.

## See also

- [`dev-log/atoll/pacific-atoll-example.md`](pacific-atoll-example.md) — the master plan this session implements Follow-up Session 1 of. (Renamed from `pacific-atol-example.md` 2026-10-07 to fix a typo.)
- [`dev-log/atoll/atoll-pacific-atoll-restructure-plan.md`](atoll-pacific-atoll-restructure-plan.md) — the pre-v3 stub this Session 1 replaces for the "create `examples/pacific-atoll/`" half.
- [`dev-log/atoll/atoll-fundamentals-revisited.md`](atoll-fundamentals-revisited.md) — the canonical contracts (router, federation, mount, remote-discovery) that the subsequent sessions implement.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/pacific-atoll/build.gradle` | 2026-10-07 14:10 | New: island aggregator (`id 'archipelago.island'`). |
| `examples/pacific-atoll/README.md` | 2026-10-07 14:25 | New: atoll-level overview. |
| `examples/pacific-atoll/atoll-spring-service/build.gradle` | 2026-10-07 14:10 | New: `archipelago.spring-service` + `archipelago.spring-service-openapi`, depends on `:core:spring:web`. No JPA/Flyway. |
| `examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/PacificAtollExampleApplication.java` | 2026-10-07 14:10 | New: the BFF's `@SpringBootApplication` main class. |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/.gitkeep` | 2026-10-07 14:10 | New: tracks the empty resources dir. |
| `examples/pacific-atoll/atoll-spring-service/README.md` | 2026-10-07 14:25 | New: BFF-level doc. |
| `examples/pacific-atoll/atoll-react-ui/build.gradle` | 2026-10-07 14:10 | New: `archipelago.react-container` + `pnpmInstall { ignoreExitValue = true }`. |
| `examples/pacific-atoll/atoll-react-ui/package.json` | 2026-10-07 14:10 | New: hand-written, versioned React/Vite/TypeScript deps. No `workspace:*`. |
| `examples/pacific-atoll/atoll-react-ui/tsconfig.json` | 2026-10-07 14:10 | New: Vite + React 18 tsconfig. |
| `examples/pacific-atoll/atoll-react-ui/vite.config.ts` | 2026-10-07 14:10 | New: Vite + React plugin + `/api` proxy to BFF. No federation chrome yet. |
| `examples/pacific-atoll/atoll-react-ui/index.html` | 2026-10-07 14:10 | New: Vite default mount. |
| `examples/pacific-atoll/atoll-react-ui/pnpm-workspace.yaml` | 2026-10-07 14:10 | New: `onlyBuiltDependencies` allow-list. |
| `examples/pacific-atoll/atoll-react-ui/.gitignore` | 2026-10-07 14:10 | New: `node_modules`, `dist`, generated-client placeholder. |
| `examples/pacific-atoll/atoll-react-ui/src/main.tsx` | 2026-10-07 14:10 | New: one-line `createRoot` placeholder. |
| `examples/pacific-atoll/atoll-react-ui/src/api/generated/.gitkeep` | 2026-10-07 14:10 | New: placeholder for the future generated client. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-07 14:25 | New: SPA-level doc. |
| `settings.gradle` | 2026-10-07 14:10 | Drop the commented `atoll:` block; add `examples:pacific-atoll`, `examples:pacific-atoll:atoll-react-ui`, `examples:pacific-atoll:atoll-spring-service`. |
| `dev-log/atoll/pacific-atol-example.md` → `dev-log/atoll/pacific-atoll-example.md` | 2026-10-07 14:30 | Rename: typo fix (missing second "l"). Via `git mv`. |
| `dev-log/atoll/pacific-atoll-skeleton-session-1.md` | 2026-10-07 14:35 | New: this file. Session-of-record for the skeleton land. |
| `dev-log/atoll/README.md` | 2026-10-07 14:35 | Append: Session 1 chronology entry. |
| `dev-log/atoll/pacific-atoll-example.md` | 2026-10-07 14:35 | Append: Session 1 change log entry. |
