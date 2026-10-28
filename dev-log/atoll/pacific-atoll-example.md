# Pacific-atoll concrete example — project-creation plan

## Status

Plan landed across sessions. v1 (2026-10-07 13:00) was a
markdown-only plan that decomposed the act-mode work
into four reviewable follow-up sessions per AGENTS.md §5
and the prior chain's session-per-axis approach. v2
(13:30) and v3 (14:00) refined the decomposition in
response to user clarifications; v3 is the current shape
(eight follow-up sessions). The plan file was renamed
`pacific-atol-example.md` → `pacific-atoll-example.md`
on 2026-10-07 to fix a typo. **Follow-up session 1
(pacific-atoll directory skeleton) executed 2026-10-07
14:35** — see
[`dev-log/atoll/pacific-atoll-skeleton-session-1.md`](pacific-atoll-skeleton-session-1.md)
for the session-of-record.

This plan **supersedes** `atoll-pacific-atoll-restructure-plan.md`
(the prior chain's Session 3 stub) for the "create
`examples/pacific-atoll/`" half. The
"create `core/<tier>/atoll/` placeholders" half of Session 3
is folded into this plan as **follow-up session 5/6** (the
`core/spring/atoll/` + `core/react/atoll/` libraries) because
the user-stated principle ("framework logic in core") makes
those libraries prerequisites for pacific-atoll to stay
minimal.

**Session progress as of 2026-10-07 21:00:**

| Session | Status | Session-of-record |
|---------|--------|-------------------|
| 1 (skeleton) | Landed | [`pacific-atoll-skeleton-session-1.md`](pacific-atoll-skeleton-session-1.md) |
| 2 (`core/react/routing/`) | Landed | [`pacific-atoll-routing-session-2.md`](pacific-atoll-routing-session-2.md) |
| 3 (SPA concretion) | Landed | [`pacific-atoll-session-3-and-6-spa-concretion.md`](pacific-atoll-session-3-and-6-spa-concretion.md) |
| 4 (mount seashell-island + `core/spring/atoll/`) | **Executed** (lib + BFF + SPA concretion landed; manual browser click-through pending) | [`pacific-atoll-session-4-mount-seashell-island.md`](pacific-atoll-session-4-mount-seashell-island.md) |
| 5 (`core/spring/atoll/` lib) | Folded into Session 4 | (same) |
| 6 (`core/react/atoll/` lib) | Landed as part of Session 3 | [`pacific-atoll-session-3-and-6-spa-concretion.md`](pacific-atoll-session-3-and-6-spa-concretion.md) |
| 7 (BFF consumes BFF libs) | Pending | — |
| 8 (`core/spring/authentication` extends `/api/auth/**`) | Pending | — |

**Prerequisites cleared:** Session B of the atoll-federation
work (seashell-island as MF remote) landed 2026-10-07 17:08 —
see [`pacific-atoll-session-B-seashell-island-federation.md`](pacific-atoll-session-B-seashell-island-federation.md).

## Summary

This plan creates the reference concrete atoll at
`examples/pacific-atoll/` and lands the minimum supporting
pieces that let it host `seashell-island` end-to-end:

- A host SPA (`atoll-react-ui`) consuming
  `core/react/routing` (the cross-cutting router
  integration) and `core/react/atoll/` (the
  atoll-shape federation chrome + slim-frontend prop
  types) — adopting the Session A plan
  (`atoll-host-shell-mvp-plan.md`) at the new path.
- A host BFF (`atoll-spring-service`) consuming
  `core/spring/authentication` (extended to include the
  `/api/auth/**` URL surface) and `core/spring/atoll/`
  (the atoll-shape non-auth BFF cross-cutting
  concerns), with a pacific-atoll-specific
  `MeController` placeholder (so the generated TypeScript
  client has at least one atoll-specific method) and the
  BFF-mediated `remotes` endpoint (dev path is static;
  production path is Session C of the prior chain).
- A `core/react/routing/` library holding the **shared
  router integration** (the `RouteRegistry` *interface*,
  the mountable shell, `<Outlet />` + `<NavLink />`
  patterns). Generic; not atoll-specific.
- A `core/react/atoll/` library holding the **shared
  federation chrome** (`RemoteMount` contract,
  `RemoteRegistry` contract, federation `shared` map per
  Q15) plus the slim-frontend prop types
  (`<AlertsStrip />`, `<ProfileBadge />`, `<TopNav />`).
  Atoll-shape, generic across all atolls.
- A `core/spring/atoll/` library holding the **shared
  non-auth atoll BFF cross-cutting concerns**
  (initially: configuration endpoints; future revisions
  may add feature flags, alerts persistence, profile
  views). Auto-configured.
- `core/spring/authentication` grows to expose the
  `/api/auth/**` URL surface; pacific-atoll consumes
  the lib and inherits the endpoints via
  auto-configuration.
- `settings.gradle` uncomments the new
  `examples:pacific-atoll:*` includes and drops the dead
  `atoll:` comments.
- Stale "pending Session 3" wording in the repo-root
  `README.md`, `documentation/modules/README.md`,
  `documentation/architecture/fundamentals.md`,
  `documentation/architecture/patterns.md`, and
  `documentation/architecture/archipelago-frontend-architecture.md`
  is updated to reflect the new state.

The plan is **minimal on purpose**: pacific-atoll is a
**concrete atoll** that *consumes* the atoll-shape
libraries and provides the **concretions** (the
concrete route table, the concrete federation manifest,
the concrete `application.yml`, the atoll-specific
`MeController`). The plan's rule is **library +
concretion**: cross-cutting horizontal concerns live
under `core/<tier>/<horizontal-name>/` where
`<horizontal-name>` is the *pattern* (routing, form,
pagination, authentication, atoll-shape chrome), not
the *deployment unit* (atoll). The Glossary is
explicit on this; the plan honors it.

## Why this session exists

The auth work had a dependency the foundation couldn't paper
over: the atoll SPA must own routing before a React-side
`AuthProvider` can do redirect-and-return-to correctly.
There is no atoll today to own routing — Session 3 of the
prior chain was a stub, and the old `atoll/` root directory
was deleted by a separate cleanup commit
(`3b65466 removing old atoll project`) without the directory
ever moving to `examples/pacific-atoll/`. So this plan:

1. Creates pacific-atoll from scratch.
2. Lands the routing piece (`react-router-dom` v6 + chrome +
   `RouteRegistry` contract) **first** so the follow-up
   atoll-side `AuthProvider` session has somewhere to plug in.
3. Threads the consumer-isolation principle through: the
   **shared** atoll-horizontal concerns go to
   `core/<tier>/atoll/`; pacific-atoll only contains the
   **concrete wiring**.

## Why pacific-atoll stays minimal

The previous chain described a pacific-atoll with
`atoll-pulumi` and `atoll-pulumi-lib` siblings. That
reflected the atoll-scaffolding era when pacific-atoll was
meant to be production-shaped. Under the user-stated
"framework logic in core" framing, pacific-atoll is a
**reference concrete atoll**, not a production target:

- The pulumi side (`examples/pacific-atoll/atoll-pulumi/`)
  does not land in this plan. Pulumi is IaC-shape, not a
  library. Demonstrating pulumi is a separate, downstream
  concern that `core/pulumi` can illustrate without
  pacific-atoll needing its own stack. (Q3 in
  `atoll-open-questions.md` — Nx workspace location — is
  independent of whether pacific-atoll ships a pulumi
  stack.)
- The empty `*-lib` placeholder directories (the old
  `atoll-spring-lib`, `atoll-react-lib`) are not recreated.
  The shared atoll-horizontal concerns live in
  `core/<tier>/atoll/`; a concrete atoll does not need its
  own `*-lib` placeholder.
- The BFF is **intentionally JPA-free for pacific-atoll**.
  Different atolls may or may not have database backends;
  pacific-atoll is one that doesn't, so pacific-atoll's BFF
  does not apply `:core:spring:jpa`, Flyway, or
  Testcontainers. The framework's optionality is per-atoll:
  a future atoll whose host features need persistence can
  add it then. Pacific-atoll's BFF exposes shell-only
  endpoints (`/api/me`, `/api/shell/remotes`); the
  cross-cutting ones (`/api/auth/**`, `/api/configuration/**`)
  come in via auto-configuration from the
  `core/spring/atoll/` library.
- **Slim-frontend rule.** Pacific-atoll's React components
  are presentational + state hand-off; data, validation,
  persistence, and business rules live in the BFF.
  Components delegate via the generated SDK. The home
  landing page, the chrome's nav, alerts, and profile are
  all thin `useQuery(...)` wrappers around BFF endpoints
  served by `core/spring/atoll/` (cross-cutting) or
  pacific-atoll's own BFF (atoll-specific).
- **Concretion-not-library rule.** Pacific-atoll is a
  consumer: it imports libraries from `core/` and
  provides the concretions (the concrete route table,
  the concrete federation manifest, the concrete
  `application.yml`, the atoll-specific `MeController`).
  Pacific-atoll does not redefine cross-cutting types
  or duplicate framework logic. The cross-cutting types
  live in `core/<tier>/<horizontal-name>/` — pacific-atoll
  imports them and provides the atoll-specific
  concretion that fills them.

## Scope

This session lands **markdown only**:

- `dev-log/atoll/pacific-atoll-example.md` — this plan
  (this file).
- `dev-log/atoll/README.md` — append a chronology entry for
  this session.

This session does **not** create any directory, edit any
Gradle file, edit any source, or modify any documentation
outside `dev-log/atoll/`. The act-mode follow-up sessions
do all of that.

## What the act-mode work looks like (eight follow-up sessions)

The plan decomposes into eight follow-up sessions, in this
order. The order matters because each session's acceptance
criterion depends on the previous session having landed.

**Note on numbering:** the dependency-correct topological
order is: skeleton (1) → routing library (2) → spring/atoll
library (5) → react/atoll library (6) → auth extension (8)
→ pacific-atoll consumes SPA libraries (3) → mount
seashell-island (4) → pacific-atoll consumes BFF libraries
(7). The on-disk section order in this plan file is the
**physical** layout: 1, 2, 3, 4, 5, 6, 7, 8. The
dependency on sessions 5 and 6 from session 3 (and on
session 6 from session 4) is documented in the
prerequisite text of each affected session and acknowledged
here. The session numbers are stable across both orderings;
the physical layout was chosen so the file's
"skeleton → libraries it consumes → concretion → mount"
structure reads naturally.

The first three (skeleton → routing library → SPA
concretion) set up the host SPA's router integration.
The fourth mounts the first federated island. The fifth
through eighth build the remaining atoll-shape libraries
(`core/spring/atoll/`, `core/react/atoll/`, and the
auth-endpoint extension to `core/spring/authentication`)
and wire pacific-atoll to consume the BFF libraries.

### Follow-up session 1 — Pacific-atoll directory skeleton

- Create `examples/pacific-atoll/build.gradle` — applies
  `id 'archipelago.island'`, mirrors
  `examples/seashell-island/build.gradle`.
- Create `examples/pacific-atoll/README.md` — explains what
  pacific-atoll is, why a minimal concrete atoll exists,
  and points at `core/react/atoll/` for the shared atoll
  concerns.
- Create `examples/pacific-atoll/atoll-react-ui/` skeleton
  (placeholder `package.json`, `vite.config.ts`,
  `tsconfig.json`, `index.html`, `src/main.tsx`) — modeled
  on `examples/seashell-island/react-ui/` minus the
  federation wiring for now. Apply
  `id 'archipelago.react-container'`.
- Create `examples/pacific-atoll/atoll-spring-service/`
  skeleton — modeled on
  `examples/seashell-island/spring-service/` minus JPA/Flyway
  (pacific-atoll is the host, not a data-owning island).
  Apply `id 'archipelago.spring-service'` and
  `id 'archipelago.spring-service-openapi'`.
- `settings.gradle`: uncomment the new
  `include("examples:pacific-atoll")`,
  `include("examples:pacific-atoll:atoll-react-ui")`,
  `include("examples:pacific-atoll:atoll-spring-service")`
  lines. Drop the commented-out `atoll:` block (lines 40–45).
- `./gradlew :examples:pacific-atoll:build` succeeds
  end-to-end on a fresh checkout.
- **Acceptance**: pacific-atoll exists, builds, prints
  `BUILD SUCCESSFUL`, runs `:pnpmDev` for the SPA and
  `bootRun` for the BFF.

### Follow-up session 2 — `core/react/routing` library (cross-cutting router integration)

- Create `core/react/routing/` with `build.gradle`
  (applies `id 'archipelago.react-lib'`), `package.json`
  (named `archipelago-architecture-core-react-routing`,
  matching the `form` / `pagination` npm-naming
  convention), `tsconfig.json`, and a `README.md`
  describing what lives here.
- The library ships **type-level contracts only** (the
  framework's strong-typing + decoupled-code values):
  - The `RouteRegistry` *interface* — the shape of a
    route table entry (`{ path, element, ... }`).
  - The mountable shell types (a typed wrapper around
    `react-router-dom`'s `<BrowserRouter>` + `<Outlet />`).
  - Optional helper types (`<NavLink />`-based nav
    builders, if the type system can capture the
    pattern).
- The library does **not** ship concrete route tables;
  those are the per-consumer concretion. The
  implementations stay in pacific-atoll (the only
  consumer) until a second atoll appears.
- The library depends on `react-router-dom` v6 (peer
  dep, matching the existing Router contract in
  `atoll-fundamentals-revisited.md`).
- The `core/react/` aggregator's `package.json` and
  `pnpm-workspace.yaml` gain a `routing` workspace
  link, parallel to the existing `form` and
  `pagination` links. `settings.gradle` includes
  `core:react:routing` parallel to the existing
  `core:react:form` and `core:react:pagination`
  includes.
- **Acceptance**: `./gradlew :core:react:routing:build`
  passes; the `RouteRegistry` interface is exported
  from the package; `core/react/routing/README.md`
  documents the type-level contract.

### Follow-up session 3 — Pacific-atoll consumes `core/react/routing` + `core/react/atoll/` (SPA concretion)

This is the **SPA-side concretion session**: pacific-atoll
imports both SPA libraries and provides pacific-atoll-
specific route table + federation manifest. Depends on
follow-up sessions 2 (routing library) and 6 (react/atoll
library) having landed.

- `examples/pacific-atoll/atoll-react-ui/package.json`
  adds the two `link:` references:
  - `"archipelago-architecture-core-react-routing":`
    `link:../../../core/react/routing"`
  - `"archipelago-architecture-core-react-atoll":`
    `link:../../../core/react/atoll"`
- `examples/pacific-atoll/atoll-react-ui/vite.config.ts`:
  imports the federation chrome from `core/react/atoll/`
  (the `federationShared` map) and the `remotes.json`
  registration pattern from `core/react/routing`.
- `examples/pacific-atoll/atoll-react-ui/src/main.tsx`:
  imports the routing library's mountable shell and
  wraps the host frame in it.
- `examples/pacific-atoll/atoll-react-ui/src/shell/ShellFrame.tsx`:
  imports the routing library's `<Outlet />` and
  `<NavLink />` patterns; provides pacific-atoll's
  concrete chrome layout (empty for now; the slim-
  frontend rule applies — the nav is a thin
  `useQuery('/api/atoll/nav')` wrapper).
- `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.ts`:
  **concrete** route table — pacific-atoll's
  atoll-specific routes. Imports the `RouteRegistry`
  *interface* from `core/react/routing`; provides the
  concrete entries. Today's table is empty (no
  federation mounts yet; those land in session 4).
- `examples/pacific-atoll/atoll-react-ui/src/shell/{RemoteMount,RemoteError,Landing}.tsx`:
  the per-concretion components per the Session A
  design; they consume the federation chrome types
  from `core/react/atoll/`.
- `examples/pacific-atoll/atoll-react-ui/remotes.json`:
  new file, checked-in. Empty for now; session 4
  adds the seashell-island entry.
- **Acceptance**: navigating to `http://localhost:3000/`
  after running the host's `:pnpmDev` shows an empty
  chrome with a top nav. The host SPA imports types
  from `core/react/routing` and `core/react/atoll/`;
  no federation chrome is defined in pacific-atoll.


### Follow-up session 4 — Mount seashell-island as the first hosted remote

This session depends on **three** prior pieces:

- **Session B of the prior chain**
  (`atoll-pagination-federation-plan.md`) must have
  executed, so `examples/seashell-island/react-ui/`
  has `@module-federation/vite` +
  `exposes: { './HomePage': ... }` +
  `src/module-entry.ts`. Without Session B, pacific-atoll
  has nothing to mount. (Seashell-island today has none
  of this wiring; Session B is unlanded.)
- **Follow-up session 6** must have landed, so
  `core/react/atoll/` ships the federation chrome
  (`RemoteMount` props type, `RemoteRegistry`
  interface, `federationShared` map).
- **Follow-up session 3** must have landed, so
  pacific-atoll's `RouteRegistry` and federation
  concretion exist.

When all three prerequisites exist:

- `examples/pacific-atoll/atoll-react-ui/remotes.json` is
  updated with the seashell-island entry's **concrete
  URL** (the URL Session B picked).
- `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.ts`
  gains a `/seashell` route pointing at
  `seashell-island@http://localhost:5173/remoteEntry.js` →
  `./HomePage`. The route entry uses the
  `RemoteRegistry` and `RemoteMount` types from
  `core/react/atoll/`.
- **Acceptance**: navigating to `/seashell` on the host
  renders seashell-island's `<HomePage />` inside the
  host's chrome. The example's BFF (port 8080) is
  reachable from the host via the existing `/api` proxy
  or a future host-side proxy decision (see Open
  Questions below).

### Follow-up session 5 — `core/spring/atoll/` library (non-auth BFF cross-cutting concerns)

- Create `core/spring/atoll/` with `build.gradle`
  (applies `id 'archipelago.spring-lib'`) and a
  `README.md` describing what lives here (the atoll
  auto-configuration that wires in the non-auth
  cross-cutting concerns).
- Define the atoll BFF library shape:
  - Package: `com.archipelago.core.atoll` (cross-cutting
    concerns) under
    `src/main/java/com/archipelago/core/atoll/`.
  - The library is **non-data-owning by default**
    (matches pacific-atoll's stance; future revisions
    can add JPA-backed configuration if a future atoll
    needs it).
  - Auto-configured via
    `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
    — same pattern as
    `core/spring/authentication/google/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.
  - The library registers an `@AutoConfiguration` that
    wires the cross-cutting endpoints (no pacific-atoll-
    side code; the consumer BFF gets them via
    auto-config).
- Initial cross-cutting concern: **configuration
  endpoints.** `/api/atoll/configuration/me`,
  `/api/atoll/configuration/feature-flags`. Bound from
  `@ConfigurationProperties(prefix = "archipelago.atoll.configuration")`.
  Auth endpoints do **not** live here — they live in
  `core/spring/authentication` (session 5).
- Add a `core/spring/atoll/build.gradle` test source
  set that boots a tiny `@SpringBootTest` consumer (a
  test-only app under
  `src/test/java/.../AtollLibraryConsumerIT.java`) to
  verify the auto-config registers the configuration
  endpoints without the consumer redeclaring them.
- **Acceptance**: `./gradlew :core:spring:atoll:build`
  passes; the consumer IT confirms the auto-config
  surface; `META-INF/.../AutoConfiguration.imports`
  lists the atoll auto-configuration.

### Follow-up session 6 — `core/react/atoll/` library (federation chrome + slim-frontend prop types)

- Create `core/react/atoll/` with `build.gradle` (applies
  `id 'archipelago.react-lib'`), `package.json` (named
  `archipelago-architecture-core-react-atoll`), and a
  `README.md` describing what lives here.
- Move the **type-level contracts only** from pacific-atoll
  into `core/react/atoll/`:
  - Federation chrome contracts: `RemoteMount` props
    type, `RemoteRegistry` interface, the federation
    `shared` map per Q15 (in
    `atoll-open-questions.md`).
  - Slim-frontend prop types: `<AlertsStrip />` props
    type, `<ProfileBadge />` props type, `<TopNav />`
    props type (all consume a generated SDK shape and
    render; no data shaping in the component).
- The library does **not** ship the `RouteRegistry`
  *interface* — that lives in `core/react/routing` (a
  routing chrome is a horizontal concern at the
  framework level, not atoll-specific). The library does
  not ship the federation `RemoteMount` *implementation*;
  that stays in pacific-atoll until a second atoll
  appears.
- The `core/react/` aggregator's `package.json` and
  `pnpm-workspace.yaml` gain an `atoll` workspace link,
  parallel to the existing `routing`, `form`, and
  `pagination` links. `settings.gradle` includes
  `core:react:atoll` parallel to the existing
  `core:react:routing`, `core:react:form`, and
  `core:react:pagination` includes.
- Close Q15 (`atoll-open-questions.md` §15): the
  `federationShared` map's canonical home is now
  `core/react/atoll/`, pacific-atoll imports it.
- **Acceptance**: `./gradlew :core:react:atoll:build`
  passes; the federation chrome + slim-frontend prop
  types are exported; Q15 close-out lands in the same
  commit.

### Follow-up session 7 — Pacific-atoll consumes BFF libraries (`core/spring/atoll` + `core/spring/authentication`)

This is the **BFF-side concretion session**: pacific-atoll
imports the BFF libraries and the atoll-specific
`MeController` placeholder. Depends on follow-up
sessions 1, 5, and 8 having all landed.

- `examples/pacific-atoll/atoll-spring-service/build.gradle`
  adds two `implementation` lines:
  - `implementation project(':core:spring:atoll')` —
    pacific-atoll's BFF now inherits the
    `/api/atoll/configuration/**` endpoints via
    auto-config; no pacific-atoll-written code for
    those.
  - `implementation project(':core:spring:authentication')` —
    pacific-atoll's BFF now inherits the
    `/api/auth/**` endpoints via auto-config; no
    pacific-atoll-written code for those.
- `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml`
  declares the atoll config prefix
  (`archipelago.atoll.configuration.*`) and the auth
  provider selection (e.g.,
  `archipelago.security.google.client-id: ...` per
  `core/spring/authentication/google/README.md` line 38).
  Pacific-atoll's concretion here is the **values**;
  the library is the contract.
- `examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/shell/MeController.java`
  (and `MeResponse.java`): pacific-atoll's atoll-specific
  BFF endpoints (the placeholder `MeController` so the
  `react-typescript-client` generator has at least one
  atoll-specific method to render). Java package
  `com.archipelago.pacific.atoll.shell`.
- The slim-frontend rule applies to the SPA side: the
  atoll-specific `<Home />` landing page is a thin
  `useQuery('/api/atoll/home')` wrapper around a BFF
  endpoint. (Future revisions may add an atoll-specific
  home endpoint; for now the atoll landing page is
  served by the cross-cutting `core/spring/atoll/`
  configuration surface.)
- **Acceptance**: `./gradlew :examples:pacific-atoll:build`
  passes; the SPA's generated SDK includes
  `/api/auth/me`, `/api/atoll/configuration/me`, plus
  the atoll-specific `MeController`; the BFF's
  `actuator/health` returns 200 without any
  pacific-atoll-written auth or configuration
  controller code (the libraries' auto-configs
  register them).

### Follow-up session 8 — `core/spring/authentication` extended with auth endpoints

This session **grows** the existing `core/spring/authentication`
library (rather than creating a new one) to expose
the atoll-facing URL surface. The library continues
to own the SPI + filter + provider composition; this
session adds the `@RestController`s for the host
URL surface and registers them via the library's
existing auto-configuration.

- New endpoints in `core/spring/authentication`:
  - `GET /api/auth/me` — returns the current
    `AuthenticatedUser` (the existing SPI type).
  - `POST /api/auth/login` — initiates the provider's
    login flow (delegates to the configured provider
    sibling — `:google` today, future `:microsoft`,
    etc.).
  - `GET /api/auth/callback` — handles the provider's
    callback (delegates to the configured provider
    sibling).
  - `POST /api/auth/logout` — invalidates the current
    session.
- The endpoints are wired via the library's existing
  `@AutoConfiguration` (no pacific-atoll-side
  configuration needed; pacific-atoll declares
  `implementation project(':core:spring:authentication')`
  and inherits them).
- Add a `core/spring/authentication` test source set
  that boots a `@SpringBootTest` consumer (a test-only
  app) with a fake provider to verify the URL surface
  without hitting a real IDP.
- **Acceptance**: `./gradlew :core:spring:authentication:build`
  passes; the consumer IT confirms the four endpoints
  resolve under `/api/auth/**`; pacific-atoll, once it
  declares the dependency, gets the endpoints via
  auto-config.


## Markdown reviewed (AGENTS.md §3 mandatory field)

- `/AGENTS.md` (workspace context, rules).
- `/README.md` (project tree; lines 14–24 still reference
  deleted `atoll/` and `[pending Session 3]` pacific-atoll).
- `/documentation/architecture/fundamentals.md` (Glossary
  §"Pacific-atoll" row at line 635; Framework Values
  §"Functional Organization" + §"Consumer-isolation
  principle").
- `/documentation/architecture/archipelago-frontend-architecture.md`
  (line 497 "Master SPA shell" wording).
- `/documentation/architecture/patterns.md` (lines 76–77
  still reference `atoll/atoll-spring-lib` /
  `atoll/atoll-react-lib`).
- `/documentation/modules/README.md` (rows at lines 15 and
  24 say "Pending Session 3").
- `/settings.gradle` (lines 40–45: commented-out
  `atoll:` includes).
- `/examples/README.md` (rules: examples don't add new
  framework conventions; examples aren't deployed).
- `/examples/seashell-island/README.md` (full, in context).
- `/examples/seashell-island/{build.gradle,spring-service/build.gradle,react-ui/{vite.config.ts,package.json,build.gradle,src/main.tsx,src/HomePage.tsx}}`
  (consumed as-is by pacific-atoll; the federation wiring
  is the dependency).
- `/dev-log/atoll/README.md` (chronology — file this plan
  lands alongside).
- `/dev-log/atoll/atoll-scaffolding.md` (full, historical).
- `/dev-log/atoll/atoll-fundamentals-revisited.md` (full,
  contract definitions).
- `/dev-log/atoll/atoll-terminology-and-restructure-plan.md`
  (full, canonical glossary).
- `/dev-log/atoll/atoll-library-isolation-plan.md` (full).
- `/dev-log/atoll/atoll-seashell-island-rename-plan.md`
  (full, executed).
- `/dev-log/atoll/atoll-pacific-atoll-restructure-plan.md`
  (full, Session 3 stub this plan supersedes for the
  "create pacific-atoll/" half; the
  `core/<tier>/atoll/` placeholder half is folded in).
- `/dev-log/atoll/atoll-host-shell-mvp-plan.md` (full —
  this plan adopts its scope into pacific-atoll with
  post-terminology paths).
- `/dev-log/atoll/atoll-pagination-federation-plan.md`
  (full — Session B; pre-requisite for follow-up session
  3).
- `/dev-log/atoll/atoll-open-questions.md` (full — Q2
  closed, Q3 deferred, Q15 open, Q16 tracked).
- `/core/spring/authentication/{README.md,src/main/java/.../AuthenticationFilter.java}`
  (read in context — confirms there's no React-side
  `AuthProvider` yet; routing is the blocker).
- `/core/spring/authentication/google/README.md` (read in
  context — confirms the `META-INF/spring/.../AutoConfiguration.imports`
  pattern that `core/spring/atoll/` and the auth-endpoint
  extension to `core/spring/authentication` will follow).
- `/core/react/{form,pagination}/package.json` (read in
  context — confirms the `archipelago-architecture-core-react-<name>`
  npm-naming convention that `core/react/routing` and
  `core/react/atoll/` will follow).
- `/core/react/{form,pagination,build.gradle,package.json,tsconfig.json,pnpm-workspace.yaml}`
  (read in context — confirms the workspace-link +
  Gradle-include shape that `core/react/routing` and
  `core/react/atoll/` will mirror in `core/react/`'s
  aggregator).

No file exceeded the read cap. No tool output was truncated.


## Constraints extracted

- `core/` is a **library island**, JPA-free on the
  `spring-lib` side; ships patterns + reference
  implementations, not product code.
- **Consumer-isolation principle** (a documented framework
  value in `fundamentals.md`): `core/` source may not
  reference any `examples/<name>/` from its shipped
  artifacts.
- **Examples rule** (`examples/README.md`): examples are
  reference islands, not deployed; examples **must not**
  add new framework conventions.
- **Atoll terminology** (per
  `documentation/architecture/fundamentals.md` Glossary):
  atoll = a deployment unit; pacific-atoll = the
  reference concrete atoll. **Horizontal concerns** are
  patterns that cross island boundaries inside one
  atoll; per the Glossary, they live under
  `core/<tier>/<horizontal-name>/` where
  `<horizontal-name>` is the *pattern* (routing, form,
  pagination, authentication, federation chrome), not
  the *deployment unit* (atoll). The concrete atoll's
  role is to **include** those libraries and provide
  the **concretions** (concrete route table, concrete
  federation manifest, concrete `application.yml`,
  atoll-specific endpoints). Concretions are the only
  places where pacific-atoll writes code; the cross-
  cutting types live in `core/<tier>/<horizontal-name>/`.
- **Remote-discovery contract** (Q2 closed): dev =
  `remotes.json`; production = BFF-mediated SSM lookup.
- **Router contract**
  (`atoll-fundamentals-revisited.md` §"The router
  contract"): `react-router-dom` v6, `BrowserRouter` +
  `Routes` + `Route` + `Outlet` + `NavLink`. Data-router
  deferred.
- **BFF module-federation contract**: atoll BFF's
  `MeController` is the documented placeholder so the
  generated TypeScript client has at least one method.
- **Slim-frontend rule** (user-stated, this session):
  pacific-atoll's React components are presentational +
  state hand-off. Data, validation, persistence, and
  business rules live in the BFF. The home landing page,
  chrome, profile, and alerts are thin `useQuery(...)`
  wrappers around BFF endpoints. No `useEffect` for data
  fetching; no client-side validation mirrors; no
  client-side business logic.
- **Library-first BFF model**: pacific-atoll's BFF
  consumes **two** libraries — `core/spring/atoll/`
  for the non-auth cross-cutting concerns
  (configuration endpoints today; future feature
  flags, alerts persistence, profile views) and
  `core/spring/authentication` for the auth endpoints
  (after the round-4 plan extends that lib with the
  `/api/auth/**` URL surface). Both libraries'
  cross-cutting endpoints come in via Spring Boot's
  auto-configuration, not via pacific-atoll-written
  controllers. The consumer pattern is identical to
  how `core/spring/authentication/google/` registers
  its provider via
  `META-INF/spring/.../AutoConfiguration.imports`.
- **Atoll data-ownership is optional, per-atoll**: the
  framework does not require atolls to own data.
  Pacific-atoll is a non-data-owning atoll; future atolls
  that need persistence can apply `:core:spring:jpa` +
  Flyway + Testcontainers to their own BFF. The optionality
  is documented, not enforced.

## Ordering rationale

Why this order:

1. **Directory skeleton first** — everything else depends
   on the directory existing in Gradle's view.
2. **Routing + chrome second** — Session B
   (`atoll-pagination-federation-plan.md`) is unlanded;
   the example has no MF manifest yet. Pacific-atoll
   can't mount it anyway, so it might as well land the
   routing chrome first.
3. **Mount seashell-island third** — requires both
   routing chrome and Session B's federation bits.
4. **`core/react/atoll/` extraction fourth** — needs two
   consumers before the implementations move.
   Pacific-atoll alone doesn't justify the move; the
   auth-on-the-shell session that comes after provides
   it.

The auth-on-the-shell session is **explicitly out of
scope** for this plan. It lands after follow-up session 2
(routing exists) and after follow-up session 4
(`core/react/atoll/` is populated enough to host the
`AuthProvider`). The auth session plan is a separate file
under `dev-log/authentication/`.


## What this plan does NOT do

- Create `examples/pacific-atoll/atoll-pulumi/` or
  `examples/pacific-atoll/atoll-pulumi-lib/`. (Pulumi is
  out of scope per "Why pacific-atoll stays minimal"
  above.)
- Land Session B's seashell-island federation bits.
  (That's `atoll-pagination-federation-plan.md`'s scope;
  this plan *consumes* it but doesn't *do* it.)
- Land the production-side `BFF-mediated SSM remotes`
  endpoint. (That's the unlanded Session C of the prior
  chain. Pacific-atoll ships the **dev** `remotes.json`
  path now; the BFF endpoint is a separate session once
  a deployment target is identified.)
- Land the atoll-side `AuthProvider`. (Out of scope; the
  dependency this plan unblocks.)
- Modify `core/spring/authentication` or add
  `core/react/authentication`.
- Add a `@RestController` for `/api/seashell/page` to
  the pacific-atoll BFF. Pacific-atoll hosts islands;
  it does not reimplement their endpoints. The host
  fetches island data through a future host-side proxy
  (out of scope).
- Add `/api/auth/**` controllers in pacific-atoll's
  BFF. Those endpoints come from the
  `core/spring/authentication` library (extended in
  follow-up session 8) via auto-configuration;
  pacific-atoll consumes that lib in follow-up session 7
  and inherits the endpoints — no pacific-atoll-written
  controllers for this surface.
- Define routing chrome (the `RouteRegistry` *interface*,
  the mountable shell, `<Outlet />` / `<NavLink />`
  patterns) in `examples/pacific-atoll/atoll-react-ui/`.
  Routing is a horizontal concern at the framework
  level (per the Glossary's "Horizontal concern" row);
  the cross-cutting routing chrome lives in
  `core/react/routing` (follow-up session 2) and
  pacific-atoll imports it as a library (follow-up
  session 3) and provides the atoll-specific route
  table. Routing chrome is **not** atoll-specific and
  is **not** defined in pacific-atoll.
- **A future atoll that owns host data** (alerts
  persistence, profile storage, configuration state) can
  apply `:core:spring:jpa` + Flyway + Testcontainers to
  its own BFF. This plan documents that pacific-atoll is
  one example of a non-data-owning atoll; the framework
  does not require either shape, and the choice is
  per-atoll.
- Strip the `[pending Session 3]` wording from
  `documentation/architecture/fundamentals.md`,
  `documentation/architecture/patterns.md`,
  `documentation/architecture/archipelago-frontend-architecture.md`,
  `documentation/modules/README.md`, and the repo-root
  `README.md`. (Each update is a 1–3 line doc edit and
  belongs in the follow-up session that creates the
  directory it documents, so the doc update and the
  directory creation land in the same commit and review.)
- Touch `core/` source beyond the new
  `core/react/atoll/` placeholder. (The consumer-
  isolation principle forbids `examples/` references in
  `core/` source; pacific-atoll's contract is to **not**
  import from `examples/` and to provide what islands
  import from `core/react/atoll/` instead.)

## Acceptance criterion (this session)

- `dev-log/atoll/pacific-atoll-example.md` exists,
  contains this content, and is referenced from
  `dev-log/atoll/README.md`'s chronology in this same
  session.
- No code, Gradle, source, or non-`atoll/` markdown
  files are modified by this session.

## Acceptance criteria (per follow-up session)

**Session 1** (skeleton): `./gradlew :examples:pacific-atoll:build`
succeeds from the repo root on a fresh checkout.

**Session 2** (`core/react/routing` library):
`./gradlew :core:react:routing:build` passes; the
`RouteRegistry` interface is exported from the package;
`core/react/routing/README.md` documents the type-level
contract.

**Session 3** (Pacific-atoll consumes SPA libraries):
navigating to `http://localhost:3000/` after running the
host's `:pnpmDev` shows an empty chrome with a top nav.
The host SPA imports types from `core/react/routing` and
`core/react/atoll/`; no federation chrome is defined in
pacific-atoll.

**Session 4** (Mount seashell-island): navigating to
`/seashell` renders seashell-island's `<HomePage />`
inside the host chrome (requires Session B of the prior
chain to have landed).

**Session 5** (`core/spring/atoll/` library):
`./gradlew :core:spring:atoll:build` passes; the consumer
IT confirms the auto-config registers the configuration
endpoints; `META-INF/.../AutoConfiguration.imports`
lists the atoll auto-configuration.

**Session 6** (`core/react/atoll/` library):
`./gradlew :core:react:atoll:build` passes; the federation
chrome + slim-frontend prop types are exported; Q15
close-out lands in the same commit.

**Session 7** (Pacific-atoll consumes BFF libraries):
`./gradlew :examples:pacific-atoll:build` passes; the SPA's
generated SDK includes `/api/auth/me`,
`/api/atoll/configuration/me`, plus the atoll-specific
`MeController`; the BFF's `actuator/health` returns 200
without any pacific-atoll-written auth or configuration
controller code (the libraries' auto-configs register
them).

**Session 8** (`core/spring/authentication` extended with
auth endpoints): `./gradlew :core:spring:authentication:build`
passes; the consumer IT confirms the four endpoints
resolve under `/api/auth/**`; pacific-atoll, once it
declares the dependency, gets the endpoints via
auto-config.

## Open questions (raised by this plan)

- **Dev port for pacific-atoll.** Session A uses `:3000`;
  the example uses `:5173`; the host's Vite config will
  pick one. Defer to the act-mode session.
- **`/api` proxy host-side.** When seashell-island is
  hosted (Session 3), its `/api` calls (which today hit
  `http://localhost:8080` via the example's own Vite
  proxy) need to be redirected from the host. Two
  options:
  A. Host proxies `/api` to the example's BFF (Vite-level
     config in pacific-atoll's `vite.config.ts`).
  B. Host mounts the example with a relative base URL
     and the example's BFF CORS config is widened.
  Defer until Session 3 lands; document the decision in
  the Session 3 plan.
- **Which non-auth cross-cutting concerns land in the
  initial `core/spring/atoll/`?** Configuration only,
  per the round-4 user clarification. Auth endpoints
  belong in `core/spring/authentication` (follow-up
  session 8 extends that library); they are not part
  of `core/spring/atoll/`'s scope. Future revisions
  of `core/spring/atoll/` may add feature flags,
  alerts persistence, profile views — but the
  *initial* library lands with the smallest set that
  demonstrates the auto-config pattern. Defer the
  follow-on concerns to separate sessions tracked in
  `dev-log/atoll/atoll-open-questions.md`.
- **Slim-frontend rule enforcement.** Today's plan
  documents the rule operationally (a reviewer greps
  for `useEffect` + client-side validation in
  pacific-atoll's `atoll-react-ui/src/`). A test or
  lint rule could enforce it mechanically; out of scope
  for this plan but worth a follow-up open question in
  `dev-log/atoll/atoll-open-questions.md`.
- **Should `core/react/routing` ship a default
  `<RoutingShell />` *implementation*, or only the
  type-level contracts?** Today's plan (round-4) keeps
  the implementation in pacific-atoll until a second
  atoll appears. The user's library + concretion
  framing implies type-level by default; a future
  revision may move the implementation up once a
  second atoll consumes the lib. Defer.

## See also

- `dev-log/atoll/atoll-fundamentals-revisited.md` —
  canonical contracts (router, federation, mount,
  remote-discovery).
- `dev-log/atoll/atoll-terminology-and-restructure-plan.md` —
  canonical glossary; "concrete atoll" / "horizontal
  concern" definitions.
- `dev-log/atoll/atoll-host-shell-mvp-plan.md` — Session
  A design, adopted at the new path by this plan.
- `dev-log/atoll/atoll-pagination-federation-plan.md` —
  Session B; pre-requisite for follow-up session 4.
- `dev-log/atoll/atoll-pacific-atoll-restructure-plan.md` —
  prior-chain Session 3 stub, superseded for the
  "create `examples/pacific-atoll/`" half by this plan.
- `dev-log/atoll/atoll-open-questions.md` — Q15
  (canonical home for the `federationShared` map, closed
  by follow-up session 6).
- `documentation/architecture/fundamentals.md` §"Glossary"
  + §"Consumer-isolation principle" — the architectural
  values this plan honors.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/pacific-atoll-example.md` (renamed from `pacific-atol-example.md` 2026-10-07, typo fix) | 2026-10-07 13:00 | New: plan for creating the `examples/pacific-atoll/` concrete atoll. Adopts Session A at the new path, names the routing-piece-first ordering the auth work depends on, threads the consumer-isolation principle (shared concerns → `core/<tier>/atoll/`; concrete wiring → `pacific-atoll`). Decomposes the act-mode work into four reviewable follow-up sessions. Markdown-only; no code, Gradle, or non-`atoll/` markdown changes. |
| `dev-log/atoll/pacific-atoll-example.md` (renamed from `pacific-atol-example.md` 2026-10-07, typo fix) | 2026-10-07 13:30 | v2 revisions per user clarification in plan mode. (1) Sharpened the JPA-free bullet: pacific-atoll is *one example* of a non-data-owning atoll; the framework's optionality is per-atoll. (2) Added the slim-frontend rule: pacific-atoll's React components are presentational + state hand-off; data, validation, persistence, and business rules live in the BFF. (3) Promoted `core/spring/atoll/` from a deferred placeholder to a real library from the start, with auth + configuration as the initial cross-cutting concerns; consumer pattern mirrors `core/spring/authentication/google/`. (4) Restructured the four-session decomposition into six: skeleton → routing → mount seashell-island → `core/spring/atoll/` library → `core/react/atoll/` library → pacific-atoll consumes both. (5) Updated constraints, what-this-plan-doesn't-do, acceptance criteria, and open-questions sections to match. Markdown-only; no code, Gradle, or non-`atoll/` markdown changes. |
| `dev-log/atoll/pacific-atoll-example.md` (renamed from `pacific-atol-example.md` 2026-10-07, typo fix) | 2026-10-07 14:00 | v3 revisions per round-4 user clarification. (1) Moved **auth endpoints out of `core/spring/atoll/` into `core/spring/authentication`** — the existing auth library is extended (follow-up session 8) to expose the `/api/auth/**` URL surface; pacific-atoll consumes that lib. `core/spring/atoll/` narrows to non-auth atoll BFF cross-cutting concerns (configuration only initially). (2) Introduced **`core/react/routing`** as a new tier-sibling (parallel to `core/react/form` / `core/react/pagination`) for the cross-cutting routing chrome (the `RouteRegistry` *interface*, the mountable shell, `<Outlet />` + `<NavLink />` patterns). Routing is a framework-level horizontal concern; it is **not** atoll-specific and is **not** defined in pacific-atoll. (3) Restated pacific-atoll's role as **concretion-not-library**: pacific-atoll is a consumer that imports libraries from `core/` and provides atoll-specific concretions. (4) Restructured the six-session decomposition into eight: skeleton → `core/react/routing` library → pacific-atoll consumes SPA libraries (routing + atoll) → mount seashell-island → `core/spring/atoll/` library (configuration only) → `core/react/atoll/` library (federation chrome + slim-frontend prop types) → pacific-atoll consumes BFF libraries (`core/spring/atoll` + `core/spring/authentication`) → `core/spring/authentication` extended with auth endpoints. (5) Updated constraints, what-this-plan-doesn't-do, acceptance criteria, open-questions, and see-also sections to match. (6) On-disk section order is the physical layout; the §"What the act-mode work looks like" intro explicitly notes the topological-order vs physical-order distinction. Markdown-only; no code, Gradle, or non-`atoll/` markdown changes. |
| `examples/pacific-atoll/{build.gradle,atoll-react-ui/,atoll-spring-service/}` (12 new files) | 2026-10-07 14:35 | Session 1 executed (Follow-up session 1 of this plan). Manual scaffold — no `ScaffoldIslandPlugin` (per user: revisit the plugin once pacific-atoll's needs are clearer). Island builds end-to-end; BFF `bootRun` starts in 1.055s. See `dev-log/atoll/pacific-atoll-skeleton-session-1.md` for the session-of-record. |
| `settings.gradle` | 2026-10-07 14:35 | Session 1: drop the commented `atoll:` block; add `examples:pacific-atoll`, `examples:pacific-atoll:atoll-react-ui`, `examples:pacific-atoll:atoll-spring-service`. |
| `dev-log/atoll/pacific-atol-example.md` → `dev-log/atoll/pacific-atoll-example.md` | 2026-10-07 14:30 | Session 1: rename — typo fix (missing second "l"). Via `git mv`. |
| `dev-log/atoll/pacific-atoll-skeleton-session-1.md` | 2026-10-07 14:35 | Session 1: new — session-of-record for the skeleton land. Markdown-only. |
| `dev-log/atoll/README.md` | 2026-10-07 14:35 | Session 1: append Session 1 chronology entry. |
| `core/react/routing/{build.gradle,package.json,tsconfig.json,pnpm-workspace.yaml,.gitignore,README.md,src/types.ts,src/index.ts}` (8 new files) | 2026-10-07 14:40 | Session 2 executed (Follow-up session 2 of this plan). New framework-level horizontal-concern library; types-only. `:core:react:routing:assemble` + `:core:react:routing:buildReactLib` + `:core:react:routing:pnpmTest` all pass. Sibling `:core:react:form` / `:core:react:pagination` / `:examples:pacific-atoll:*` still pass (no regression). See `dev-log/atoll/pacific-atoll-routing-session-2.md` for the session-of-record. |
| `settings.gradle` | 2026-10-07 14:40 | Session 2: add `include("core:react:routing")` next to the existing `core:react:form` / `core:react:pagination` includes. |
| `dev-log/atoll/pacific-atoll-routing-session-2.md` | 2026-10-07 14:40 | Session 2: new — session-of-record for the routing-library land. Markdown-only. |
| `dev-log/atoll/README.md` | 2026-10-07 14:40 | Session 2: append Session 2 chronology entry. |
| `dev-log/atoll/pacific-atoll-example.md` | 2026-10-07 14:40 | Session 2: append Session 2 change-log entry (this row). |

| `core/react/atoll/{build.gradle,package.json,tsconfig.json,pnpm-workspace.yaml,.gitignore,README.md,src/types.ts,src/index.ts,src/federation-shared.ts}` (9 new files) | 2026-10-07 14:55 | Session 6 (combined with Session 3) executed. New atoll-shape horizontal-concern library; types-only for the prop contracts; `federationShared` runtime export per Q15 close-out. `:core:react:atoll:assemble` + `:core:react:atoll:pnpmTest` pass; `:core:react:routing` / `:core:react:form` / `:core:react:pagination` all still pass (no regression). Pacific-atoll consumes the lib via the `./federation-shared` subpath. |
| `settings.gradle` | 2026-10-07 14:55 | Add `include("core:react:atoll")` next to the existing `core:react:routing` / `core:react:form` / `core:react:pagination` includes. |
| `examples/pacific-atoll/atoll-react-ui/{package.json,vite.config.ts,src/main.tsx,remotes.json,src/styles.css,src/shell/{RouteRegistry,RemoteRegistry,RemoteMount,RemoteError,ErrorBoundary,Landing,ShellFrame}.{ts,tsx}}` (12 new/modified files) | 2026-10-07 14:55 | Session 3 (combined with Session 6) executed. Pacific-atoll SPA consumes both `core/react/routing` and `core/react/atoll`; wraps the mount in `<BrowserRouter>` + `<Routes>` + `ShellFrame` layout; concrete `RouteRegistry` (one entry — `Landing` at `/`); federation chrome (`RemoteMount`, `RemoteRegistry`, `RemoteError`, `ErrorBoundary`) in place for Session 4. `:examples:pacific-atoll:atoll-react-ui:assemble` + `:buildReact` (Vite) pass; Vite dev server boots clean (HTTP 200 on `/`). |
| `dev-log/atoll/atoll-open-questions.md` | 2026-10-07 14:55 | Q15 close-out: `federationShared` extraction to `core/react/atoll/` lands. |
| `dev-log/atoll/pacific-atoll-session-3-and-6-spa-concretion.md` | 2026-10-07 14:55 | New: this session's session-of-record. Markdown-only. |
| `examples/pacific-atoll/README.md` + `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-07 14:55 | Status block: flip Session 3 and Session 6 to "landed"; clarify routing chrome in `core/react/routing/`, federation chrome in `core/react/atoll/`. |
| `dev-log/atoll/README.md` | 2026-10-07 14:55 | Append Session 3+6 chronology entry. |

| `examples/seashell-island/react-ui/package.json` | 2026-10-07 17:08 | Session B executed. Added `archipelago-architecture-core-react-atoll: link:../../../core/react/atoll` to `dependencies`. Added `@module-federation/enhanced@^0.6.0` and `@module-federation/vite@^1.0.0` to `devDependencies`. Resolved: `enhanced@0.6.16`, `vite@1.23.2`. |
| `examples/seashell-island/react-ui/src/module-entry.ts` | 2026-10-07 17:08 | Session B: new — the federation surface. Re-exports `HomePage` only. |
| `examples/seashell-island/react-ui/src/index.ts` | 2026-10-07 17:08 | Session B: appended `export * from './module-entry';` with a comment explaining the federation-vs-package surface split. |
| `examples/seashell-island/react-ui/vite.config.ts` | 2026-10-07 17:08 | Session B: added `@module-federation/vite`'s `federation()` plugin — `name: 'seashell'`, `filename: 'remoteEntry.js'`, `exposes: { './HomePage': './src/HomePage.tsx' }`, `shared: federationShared` (imported from `core/react/atoll` via the lib's `./federation-shared` subpath). Header comments updated. |
| `examples/seashell-island/react-ui/pnpm-lock.yaml` | 2026-10-07 17:08 | Session B: updated by `pnpm install` to include the three new deps. |
| `examples/seashell-island/README.md` | 2026-10-07 17:08 | Session B: added "Consumed as a federated remote" section at the end; added "Federation remote (Session B)" sub-section under the Status block. |
| `dev-log/atoll/pacific-atoll-session-B-seashell-island-federation.md` | 2026-10-07 17:08 | Session B: new — session-of-record. Documents the verification (`:assemble`, `vite build` production, `vite` dev server), the three terminology-pass clarifications vs. the prior plan, and the unblocking of Session 4. |
| `dev-log/atoll/README.md` | 2026-10-07 17:08 | Session B: append chronology entry. |
| `settings.gradle` | 2026-10-07 21:00 | Session 4: `include("core:spring:atoll")` (the atoll-shape BFF library; lands with the session). |
| `core/spring/atoll/build.gradle` | 2026-10-07 21:00 | Session 4: new — `id 'archipelago.spring-lib'`, `api project(":core:spring:web")`. |
| `core/spring/atoll/README.md` | 2026-10-07 21:00 | Session 4: new — module doc (mirrors `core/spring/authentication/google/README.md` consumer pattern). |
| `core/spring/atoll/.gitignore` | 2026-10-07 21:00 | Session 4: new — `build/`, `.gradle/`, IDE, OS. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java` | 2026-10-07 21:00 | Session 4: new — record `{name, scope, url, exposedModule, label, pathPrefix}`. The single POJO the BFF returns to the SPA about each island the atoll hosts. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/AtollRemotesProperties.java` | 2026-10-07 21:00 | Session 4: new — `@ConfigurationProperties(prefix = "atoll")` binder; the `List<IslandDescriptor> islands` record component extends the prefix to `atoll.islands[*].*` so the Binder correctly recognises indexed list binding. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/AtollRemotesAutoConfiguration.java` | 2026-10-07 21:00 | Session 4: new — `@AutoConfiguration` + `@EnableConfigurationProperties(AtollRemotesProperties.class)` + `@Bean` `AtollRemotesController` (with `@ConditionalOnMissingBean`) + `@Bean` `List<IslandDescriptor> atollIslands` (with `@ConditionalOnMissingBean(name = "atollIslands")`). |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/AtollRemotesController.java` | 2026-10-07 21:00 | Session 4: new — `@RestController` `@RequestMapping("/api/atoll")` exposing `GET /api/atoll/remotes` returning the bound list. |
| `core/spring/atoll/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` | 2026-10-07 21:00 | Session 4: new — single-line registration of `AtollRemotesAutoConfiguration`. |
| `examples/pacific-atoll/atoll-spring-service/build.gradle` | 2026-10-07 21:00 | Session 4: add `api project(":core:spring:atoll")`; add `staticOpenApi { controllerPackages = ['com.archipelago.pacific.atoll', 'com.archipelago.core.atoll.remotes'] }` so the static OpenAPI walker picks up the lib's controller. |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-10-07 21:00 | Session 4: new — `atoll.islands:` block with one seashell-island entry (name + scope + url + exposedModule + label + pathPrefix). |
| `examples/pacific-atoll/atoll-react-ui/src/shell/AtollMenu.tsx` | 2026-10-07 21:00 | Session 4: new — runtime-driven top-bar nav. `useEffect` fetches `GET /api/atoll/remotes`, caches in module scope, renders one `<NavLink to={pathPrefix}>{label}</NavLink>` per island. Slim-frontend rule honored. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx` | 2026-10-07 21:00 | Session 4: uncomment the `/seashell/*` route (now a `RemoteMount` concretion). |
| `examples/pacific-atoll/atoll-react-ui/src/shell/ShellFrame.tsx` | 2026-10-07 21:00 | Session 4: replace inline nav loop with `<AtollMenu />`. |
| `examples/pacific-atoll/atoll-react-ui/src/styles.css` | 2026-10-07 21:00 | Session 4: rename `atoll-topnav*` selectors to `atoll-menu*`; add `atoll-menu--error` rule. |
| `dev-log/atoll/pacific-atoll-session-4-mount-seashell-island.md` | 2026-10-07 21:00 | Session 4: new — session-of-record. Documents the lib + BFF + SPA concretion, the `@ConfigurationProperties` binder trap (and fix), and the open items for next-session pickup (browser verification, README updates, `IslandDescriptor` shape unification, Q4 closure, etc.). |
| `dev-log/atoll/README.md` | 2026-10-07 21:00 | Session 4: append chronology entry. |

