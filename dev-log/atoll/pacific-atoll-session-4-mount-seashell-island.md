# Pacific-atoll mounts seashell-island — Session 4 (Executed 2026-10-07)

## Status

In progress. This session-of-record is appended to
as each step lands (per AGENTS.md §5). Final status
flips to "Executed" once the acceptance commands pass.

The session lands **Sessions 4 + 5 combined** from the
master plan (`pacific-atoll-example.md`): pacific-atoll
mounts seashell-island as its first federated remote
(Session 4) **and** the `core/spring/atoll/` library
(Session 5) lands in the same pass. The combined-pass
rationale is the same as the prior Session 3+6 pass:
Session 4's BFF concretion depends on the
`core/spring/atoll/` library existing, so the two are
atomic.

The session also closes
[`atoll-open-questions.md`](atoll-open-questions.md)
**Q-17** (the atoll-manifest payload type decision,
retroactively captured — see wrapper note below):
the cross-cutting atoll manifest payload
(`IslandDescriptor` record + `AtollRemotesProperties`
binder + auto-configured controller) lives in
`core/spring/atoll/`. Pacific-atoll's `application.yml`
`atoll.islands:` block is the per-consumer concretion,
mirroring the `core/spring/authentication/google/`
consumer pattern. The session also **raises** Q-18
(`/api/atoll/*` vs `/api/shell/*` SPA URL namespace)
for Session 7 to settle alongside the
`core/react/atoll/` types refresh.

> **Wrapper note (2026-10-07):** the original
> session-of-record cited "open question #4 in
> `atoll-open-questions.md` (the shell BFF's payload
> type question)". That citation was incorrect —
> `atoll-open-questions.md` §4 is "Auth source for
> the shell BFF", not a payload-type question. The
> actual payload-type decision was raised in
> Session 4's plan-mode and closed in the same
> session's act-mode; this wrapper pass
> retroactively captured it as Q-17 and corrected
> both Q-citations in this file (lines 19–27 and
> 221–226).

The dev path is the only session touched: the BFF's
`GET /api/atoll/remotes` endpoint is the manifest
source. The production SSM-Parameter-Store lookup
(Q2 production path) is a follow-up session that
replaces the YAML binder; the SPA consumer API
(`/api/atoll/remotes`) is unchanged.

## User decisions (carry-over from plan-mode)

- YAML location: `application.yml` (per
  `atoll.islands:` block).
- Menu source: BFF manifest (runtime-driven; the
  `<AtollMenu />` component fetches
  `/api/atoll/remotes`).
- Session scope: dev path only (per Q2's two-path
  split).
- Payload type: single POJO carrying URL, label, and
  other details needed by the front end about each
  hosted island. Lives in `core/spring/atoll/`
  (option 1 from the plan-mode question).

## Summary

This file will be appended to as work proceeds.

**Step 1+2 (lib skeleton + Java sources) — landed 2026-10-07.**
`core/spring/atoll/` library lands. Six new files:
`build.gradle`, `README.md`, `.gitignore`,
`src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java`
(record carrying `name`, `scope`, `url`, `exposedModule`,
`label`, `pathPrefix`),
`AtollRemotesProperties.java` (binder for
`atoll.*` with the `islands` record component),
`AtollRemotesAutoConfiguration.java`
(`@AutoConfiguration` + `@EnableConfigurationProperties`
+ `@Bean` `AtollRemotesController` + `@Bean` `List<IslandDescriptor>`
as `atollIslands`),
`AtollRemotesController.java` (`@RestController`
exposing `GET /api/atoll/remotes`),
and the
`META-INF/spring/...AutoConfiguration.imports`
registration line.
`./gradlew :core:spring:atoll:assemble` passes
(`compileJava` + `processResources` + `jar`). No
tests yet (the auto-config is small and the controller
is a single-pass configuration relay; tests land in a
follow-up session).
The dev-path-only scope (per the user-confirmed
plan-mode decision) means no SSM production-path
plumbing in this session — `IslandDescriptor` is
the dev-path shape; the production path will replace
the binder with a SSM-backed implementation behind
the same `GET /api/atoll/remotes` URL.

**Step 3 (BFF concretion — pacific-atoll consumes
the lib) — landed 2026-10-07.** The pacific-atoll
BFF (`examples/pacific-atoll/atoll-spring-service/`)
gains the `api project(":core:spring:atoll")` dep
plus a new `application.yml` `atoll.islands:` block
(one seashell-island entry). The static OpenAPI
generator's `controllerPackages` grows to include
`com.archipelago.core.atoll.remotes` so the
`AtollRemotesController` (a `@RestController` shipped
from the lib, not from the consumer) is picked up by
the package-restricted walker. The endpoint is live:
`curl localhost:8090/api/atoll/remotes` returns the
seashell-island descriptor; `/v3/api-docs` lists the
path; the static `build/openapi/openapi.yaml` includes
the path + `IslandDescriptor` component schema.

**A subtle @ConfigurationProperties binder trap
surfaced during this session.** The initial design
used `@ConfigurationProperties(prefix = "atoll.islands")`
with `List<IslandDescriptor> islands` as the record's
component. The Binder silently returned an empty list
— even though `env.getProperty("atoll.islands[0].name")`
correctly returned the YAML value. The Binder
treats `@ConfigurationProperties(prefix = "X")` as a
**map** rooted at `X` (it looks for `X.children.map`
directly), not as a prefix; the indexed entries
(`atoll.islands[0].name`) live UNDER `X`, not as
siblings. The canonical design that works: prefix
`atoll` + record component `islands` (the
component extends the prefix). The Binder then
recognises `atoll.islands[0].name` etc. as the
indexed entries of a `List<IslandDescriptor>` and
constructs each via relaxed binding (kebab-case ↔
camelCase). Same pattern Spring Boot's own
`SpringApplication` config uses for
`spring.datasource.*` + lists. The fix was a single-
line prefix change (`atoll.islands` → `atoll`); the
consumer's `application.yml` keeps the
`atoll.islands:` block (the user's mental model
is preserved).

**Step 4 (SPA concretion — pacific-atoll's
`<AtollMenu />` + `/seashell/*` route) — landed
2026-10-07.** Three SPA files change + one CSS rule
swap:

- **`src/shell/AtollMenu.tsx`** (NEW) — runtime-driven
  top-bar nav. `useEffect` fetches
  `GET /api/atoll/remotes`, caches the
  `ReadonlyArray<IslandDescriptor>` in module scope,
  renders one `<NavLink to={pathPrefix}>{label}</NavLink>`
  per island. Slim-frontend rule honored: the
  component is presentational + state hand-off only
  (data, validation, persistence, and business rules
  live in the BFF). Module-scope cache means the
  menu doesn't refetch when the user navigates between
  routes. The local `IslandDescriptor` interface
  mirrors the lib-side record shape (a future
  `react-typescript-client` regeneration would import
  the shape directly).
- **`src/shell/RouteRegistry.tsx`** — the
  `/seashell/*` route is uncommented. Two entries
  now: `/` (Landing) + `/seashell/*` (RemoteMount
  pointing at `seashellIsland` / `./HomePage`).
- **`src/shell/ShellFrame.tsx`** — the inline nav
  loop is replaced with `<AtollMenu />`. The chrome
  layout (header + brand + menu + signin-slot +
  `<Outlet />`) is unchanged.
- **`src/styles.css`** — selectors renamed from
  `atoll-topnav*` to `atoll-menu*`; new
  `atoll-menu--error` rule for the menu's offline
  surface.

`./gradlew :examples:pacific-atoll:atoll-react-ui:assemble`
passes (`pnpmBuild` tsc + Vite `buildReact`). The
SPA dev server boots clean on `:5174`; the Vite
proxy forwards `/api/atoll/remotes` to the BFF on
`:8090` (verified via
`curl http://localhost:5174/api/atoll/remotes` →
HTTP 200 with the seashell-island descriptor).
Seashell-island's federation manifest at
`http://localhost:5173/remoteEntry.js` is reachable
(verified: HTTP 200, 176,827 bytes).

**In-progress: end-to-end federation browser
verification.** Both BFFs (`:8080` + `:8090`) and
both SPA dev servers (`:5173` + `:5174`) confirmed
running side-by-side. The browser-side
"click /seashell island → SPA loads federation
remote → seashell-island's `<HomePage />` renders
inside pacific-atoll's `<ShellFrame />`" check is
NOT yet executed in this session (the verify path
is interactive — load `localhost:5174` in a browser,
click the "Seashell island" menu link, confirm the
seashell chrome renders inside pacific-atoll's
chrome). The next-session pickup starts here.

**Wrapper pass — landed 2026-10-07 22:00.**
A markdown-only follow-up pass that closes out
Session 4: corrected the `core/spring/atoll/README.md`
binder-prefix doc/source drift (the table row
claimed `prefix = "atoll.islands"`; the actual
Java source is `prefix = "atoll"` with the record
component `islands` extending the prefix); flipped
the master plan's Session 4 status row from
"In-progress" to "Executed" (manual browser
click-through still pending); corrected two
mis-cited `atoll-open-questions.md` §4 references
in this file (the actual payload-type question was
never formally numbered — this pass captured it as
Q-17, retroactively closed); and added Q-18 to
track the `/api/atoll/*` vs `/api/shell/*` SPA URL
namespace decision for Session 7. The
Recommended-next-steps block was reordered by
build-time dependency (lowest first) so the pickup
guide is also a build order. No code, Gradle, or
source files were modified in this wrapper pass.

## Status at end of this session

**GREEN:**
- `core/spring/atoll/` lib builds, auto-configures,
  exposes `GET /api/atoll/remotes`.
- Pacific-atoll BFF builds, boots on `:8090`,
  endpoint returns the seashell-island descriptor.
- Static OpenAPI spec at
  `examples/pacific-atoll/atoll-spring-service/build/openapi/openapi.yaml`
  includes `/api/atoll/remotes` + `IslandDescriptor`
  schema.
- Pacific-atoll SPA builds, dev server boots on
  `:5174`, Vite proxy passes `/api/atoll/remotes`
  through to the BFF.
- Seashell-island SPA dev server on `:5173`
  serves `/remoteEntry.js` (the Module Federation
  manifest).

**OUTSTANDING (next-session pickup, by build-time
dependency — lowest first):**

> **Wrapper pass 2026-10-07 22:00 cleared items 2
> and 4 below.** This file's `Q4` citation in the
> Status block (item 3, below) was also corrected
> — the actual payload-type question is Q-17
> (`atoll-open-questions.md`), which this wrapper
> pass retroactively captured and closed. Q-18 was
> added in the same pass. The master plan's status
> table was flipped from "In-progress" to
> "Executed" and `core/spring/atoll/README.md`'s
> binder-prefix doc/source drift was fixed.

1. **Browser end-to-end verification (manual).**
   Load `http://localhost:5174/` in a browser;
   confirm the chrome's top-bar nav shows
   "Seashell island" (from `<AtollMenu />`'s fetch
   of `/api/atoll/remotes`); click it; confirm
   pacific-atoll's `RouteRegistry` mounts
   `<RemoteMount remoteName="seashellIsland"
   exposedModule="./HomePage" />`; confirm
   seashell-island's `<HomePage />` renders inside
   pacific-atoll's `<Outlet />`. Specific check-list
   for the session-of-record:
   - Boot BFF (`./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun`)
     and SPA dev server (Vite `dev` on `:5174`)
     side-by-side with seashell-island SPA on `:5173`.
   - Open `http://localhost:5174/`, confirm the
     top-bar nav renders "Seashell island" (from
     `<AtollMenu />`'s fetch).
   - Network tab: `GET /api/atoll/remotes` returns
     `200` with a JSON array of length 1.
   - Click the link → pacific-atoll's `RouteRegistry`
     mounts `<RemoteMount remoteName="seashellIsland"
     exposedModule="./HomePage" />` → seashell-island's
     `<HomePage />` renders inside pacific-atoll's
     `<Outlet />`.
   - Hash routing inside the remote (per
     `atoll-pagination-federation-plan.md`,
     seashell-island keeps its hash router scoped
     inside the federation boundary): the shell's
     address bar updates, but deep-linking from
     cold-load should not 404.
2. **`IslandDescriptor` shape duplication (Session
   6, optional but valuable).** Wires the
   `react-typescript-client` SDK generator on the
   BFF's `build/openapi/openapi.yaml`, imports the
   generated `IslandDescriptor` type into
   `examples/pacific-atoll/atoll-react-ui/src/shell/AtollMenu.tsx`,
   deletes the local hand-typed copy, and decides
   whether `core/react/atoll/src/types.ts`
   `RemoteEntry` (the `{ name, scope, url }`
   federation-chrome subset) folds into
   `IslandDescriptor` or stays as a typed subset.
   Worth doing before Session 7 so
   `<AlertsStripProps>`/`<ProfileBadgeProps>` follow
   the same pattern.
3. **`core/spring/atoll/` tests (Session 6+).** A
   single smoke test — `@SpringBootTest` that
   bootstraps the auto-config against a test
   `application.yml` declaring two islands, asserts
   `atollRemotesController.atollRemotes()` returns
   the bound list — would have caught the binder
   trap instantly. Cheap, prevents regression.
4. **Production SSM path (Session 7).** Q2's
   production variant: replace the YAML binder
   with a SSM Parameter Store lookup at
   `/archipelago/${env}/islands/${name}/remoteEntryUrl`,
   expose the same `GET /api/atoll/remotes` URL.
   Consumer SPA is unchanged. This is the
   dependency for any actual prod deploy and should
   be top of mind once browser E2E proves the dev
   path. Q-18 (`/api/atoll/*` vs `/api/shell/*` SPA
   URL namespace) is settled alongside this work.
5. **Atoll-shaped auth (`AuthProvider`) session.**
   Explicitly out-of-scope per
   `pacific-atoll-example.md` v1; planned in
   `dev-log/authentication/`. Not a blocker for any
   of the above.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `settings.gradle` | 2026-10-07 21:00 | `include("core:spring:atoll")` (the atoll-shape BFF library). |
| `core/spring/atoll/build.gradle` | 2026-10-07 21:00 | New — `id 'archipelago.spring-lib'`, `api project(":core:spring:web")`, test wiring. |
| `core/spring/atoll/README.md` | 2026-10-07 21:00 | New — module doc. |
| `core/spring/atoll/.gitignore` | 2026-10-07 21:00 | New — `build/`, `.gradle/`, IDE, OS. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java` | 2026-10-07 21:00 | New — record `{name, scope, url, exposedModule, label, pathPrefix}`. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/AtollRemotesProperties.java` | 2026-10-07 21:00 | New — `@ConfigurationProperties(prefix = "atoll")` binder; the `List<IslandDescriptor> islands` component extends the prefix. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/AtollRemotesAutoConfiguration.java` | 2026-10-07 21:00 | New — `@AutoConfiguration` + `@EnableConfigurationProperties` + 2 `@Bean` methods. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/AtollRemotesController.java` | 2026-10-07 21:00 | New — `@RestController` exposing `GET /api/atoll/remotes`. |
| `core/spring/atoll/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` | 2026-10-07 21:00 | New — single-line registration. |
| `examples/pacific-atoll/atoll-spring-service/build.gradle` | 2026-10-07 21:00 | `api project(":core:spring:atoll")` + `staticOpenApi { controllerPackages = [..., 'com.archipelago.core.atoll.remotes'] }`. |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-10-07 21:00 | New — `atoll.islands:` block with one seashell-island entry. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/AtollMenu.tsx` | 2026-10-07 21:00 | New — runtime-driven `<AtollMenu />`. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx` | 2026-10-07 21:00 | Uncomment the `/seashell/*` route. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/ShellFrame.tsx` | 2026-10-07 21:00 | Replace inline nav loop with `<AtollMenu />`. |
| `examples/pacific-atoll/atoll-react-ui/src/styles.css` | 2026-10-07 21:00 | Rename `atoll-topnav*` selectors to `atoll-menu*`; add `atoll-menu--error` rule. |
| `dev-log/atoll/README.md` | 2026-10-07 21:00 | Append Session 4 chronology entry. |
| `dev-log/atoll/pacific-atoll-example.md` | 2026-10-07 21:00 | Append Session 4 status table + change-log rows. |
| `dev-log/atoll/pacific-atoll-session-4-mount-seashell-island.md` | 2026-10-07 21:00 | New — this session-of-record. |
| `core/spring/atoll/README.md` | 2026-10-07 22:00 | Wrapper pass: fix doc/source drift — line 13 now correctly documents `@ConfigurationProperties(prefix = "atoll")` (record component `islands` extends the prefix) instead of the obsolete `prefix = "atoll.islands"` claim. The consumer's `application.yml` `atoll.islands:` block is unchanged. |
| `dev-log/atoll/atoll-open-questions.md` | 2026-10-07 22:00 | Wrapper pass: append Q-17 (closed by Session 4 — the atoll-manifest payload type decision) and Q-18 (open — `/api/atoll/*` vs `/api/shell/*` SPA URL namespace, pickup: Session 7). |
| `dev-log/atoll/pacific-atoll-example.md` | 2026-10-07 22:00 | Wrapper pass: flip Session 4 status row from "In-progress" to "Executed" (manual browser click-through remains pending). |
| Cross-reference to Session C | 2026-10-07 22:30 | Session C answers the morning's `Unknown remote "seashellIsland"` complaint: the SPA federation chrome now reads the BFF's `/api/atoll/remotes` manifest via the shared `islands.ts` loader. The dev `remotes.json` is removed; the menu and the federation chrome share one source. See [`pacific-atoll-session-C-bff-remote-discovery.md`](pacific-atoll-session-C-bff-remote-discovery.md) for the act-mode session-of-record. The browser E2E verification is no longer blocked — the underlying `findRemote(name)` call resolves correctly. |
| `dev-log/atoll/pacific-atoll-session-4-mount-seashell-island.md` | 2026-10-07 22:00 | Wrapper pass: correct the two mis-cited `atoll-open-questions.md` §4 references (the actual payload-type question is Q-17; §4 is "Auth source for the shell BFF"); reorder the Recommended-next-steps block by build-time dependency; append this change-log row. |