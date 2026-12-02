# examples/seashell-island

Standalone paginated-table example. Demonstrates the framework's
`core:spring:pagination` contract (JPA-agnostic) wired into a real
Postgres database via `core:spring:jpa` (Spring Data JPA + Flyway) and
`core:spring:pagination`'s `PaginationRequest` / `PaginationResponse` /
`PaginationMapper` contract.

## What this example demonstrates

- A two-entity domain (one-to-many) — `Beach` and `SeaShell` — with
  UUID primary keys, UUIDv7 `@Version` optimistic-locking columns
  (via the `ArchipelagoEntity` base class and `core:spring/jpa`'s
  `UuidVersionJavaType` SPI), and `createdAt` / `updatedAt` auditing
  timestamps populated by Spring Data JPA's auditing listener
  (enabled by `core:spring/jpa`'s auto-configured `JpaConfiguration`).
- A `Size` enum with a denormalised integer `displayOrder` companion
  column populated by a JPA `@PrePersist` callback.
- A Flyway migration pair (`V1__init.sql` + `V2__version_to_uuid.sql`)
  as the source of truth for the schema. JPA runs in
  `ddl-auto: validate` so any entity ↔ schema drift fails at startup.
- A Testcontainers-managed Postgres for integration tests — the same
  database the example targets in production.
- The framework's `PaginationRequest` / `PaginationResponse` /
  `PaginationMapper` contract (the eventual paginated REST endpoint
  will speak this shape end-to-end).

## Layout

```
examples/seashell-island/
├── README.md
├── build.gradle                            # applies id 'archipelago.island'
├── docker-compose.yaml                     # local Postgres for bootRun
├── spring-service/                         # BFF (Session 1)
│   ├── build.gradle                        # session G: auth deps + staticOpenApi + pnpmTest tasks
│   ├── src/main/java/com/archipelago/seashell/example/
│   │   ├── ExampleApplication.java
│   │   ├── domain/{Size,Beach,SeaShell,BeachRepository,SeaShellRepository}.java
│   │   ├── form/                           # Session 2 of forms plan
│   │   ├── shell/                          # shell controllers
│   │   ├── web/                            # WebConfig + CORS + exception handlers
│   │   └── security/                       # Session G Act 1: SeashellSecurityConfig
│   ├── src/main/resources/
│   │   ├── application.yml                 # + archipelago.security.google.client-id (Session G)
│   │   └── db/migration/{V1__init.sql,V2__version_to_uuid.sql}
│   └── src/test/java/.../ExampleApplicationIT.java
└── react-ui/                               # (see react-ui/README.md)
    ├── README.md                           # NEW (Session G + 4 docs sweep)
    ├── build.gradle                        # session G: pnpmExecProvider + pnpmTest + test
    ├── package.json                        # session G: link: deps on …-core-react-authentication + -google
    ├── vitest.config.ts                    # session G: root=pin + dedupe(react, react-dom)
    ├── vite.config.ts                      # Step 6-B base + Step 6-C allowedHosts + /api proxy
    └── src/                                # see react-ui/README.md §Layout
```

## Status

This session delivered the JPA entities + Flyway migrations (V1, V2,
V3) + the Testcontainers integration test, the BFF pagination
controller, the `findPage` repository query, and the flat
`ShellRow` projection. The
`examples/seashell-island:spring-service` BFF now exposes
`POST /api/seashell/page` (body: a framework
`PaginationRequest`) which returns a framework
`PaginationResponse<ShellRow>`, and a MockMvc IT asserts the
end-to-end shape against the Testcontainers Postgres.

The form BFF (Session 2 of `dev-log/forms-end-to-end-plan.md`)
wires `core:spring:form`'s six form endpoints plus a type-ahead
endpoint under `/api/seashell/form/...` on the `SeaShellForm`
OpenAPI tag. See "Form endpoints" below.

### Edit + Create modals (pagination ↔ forms wire-up)

The MUI X DataGrid in `<PaginationTableDemo />` is bracketed
by two affordances that open the same modal dialog
(`<SeashellDialog />` — file path
`EditSeashellDialog.tsx`; export renamed to reflect the
dual-mode shape):

- **Per-row "Edit" button.** Loads the row's full
  `ShellForm` (including `id` + `version` for optimistic
  locking) via `GET /api/seashell/form/{id}`; renders via
  the `<FormField>` dispatcher + default registry; submits
  via `PUT /api/seashell/form/{id}`. Optimistic-locking
  conflicts (`FormConflictErrorResponse`) prompt the user
  to reload.
- **Top-of-table "Create seashell" toolbar button.**
  Skips the per-row GET; seeds RHF with create-mode
  defaults (empty strings, `null` for `size` / `beach`,
  today's date for `discoveredOn`); submits via
  `POST /api/seashell/form` with `id` and `version`
  omitted (server-assigned). The conflict `<Alert>` is
  suppressed in this mode (no version, no 409 possible).

### Federation remote (Session B)

As of Session B (see
[`dev-log/atoll/pacific-atoll-session-B-seashell-island-federation.md`](../dev-log/atoll/pacific-atoll-session-B-seashell-island-federation.md)),
seashell-island is also a **Module Federation remote**. An atoll
host (e.g. pacific-atoll) can mount seashell-island's
`<HomePage />` inside its own `<ShellFrame />` chrome at runtime
via the federation manifest served from
`http://localhost:5173/remoteEntry.js`. The example's standalone
dev mode (`pnpm run dev`) continues to work as before. Provider
scope is `seashell`; the canonical `federationShared` map is
imported from `core/react/atoll` (Q15 close-out, 2026-10-07).
See the "Consumed as a federated remote" section below for the
full description and the run-side-by-side commands.

The dialog parameterises both modes via a `mode: 'edit' |
'create'` prop and an optional `shellId`; the parent's
tri-state `dialogState` discriminated union drives both.
After a successful save in either mode, the parent bumps
a `refreshTick` so the grid re-fetches the current page
(the `useCallback`-wrapped `fetchPage` identity change
re-fires the library's internal effect — no library
changes required).

The dialog uses an inline RHF `FormProvider` + `useForm`.
The framework's `<Form>` RHF wrapper is deliberately
deferred (see `core/react/form/README.md` "Why no `<Form>`
wrapper (yet)"); a follow-up session can land the wrapper
and replace this boilerplate. The beach FK expansion is
also deferred per the user's "leave it out for now" note;
the existing `(reference, endpoint, single)` tuple is
rendered as-is. See
`dev-log/forms/2026-09-22-create-row-form-dialog.md` for
the create-mode session narrative and
`dev-log/pagination/pagination-edit-row-form-dialog.md`
for the edit-mode design rationale.

Remaining work for the example: the `core/react/pagination` shared
library (Session 3) and the consumer page that renders the data
in an MUI X DataGrid (Session 4). See
`dev-log/pagination-end-to-end-plan.md` for the five-session plan.

### Home page (pre-Session-3)

`examples/seashell-island/react-ui` now mounts a `<HomePage />` (see
`src/HomePage.tsx`) in place of the bare `<HelloPanel />`. The
home page renders a small nav with three links — `Home` (`#/`),
`Hello panel` (`#/hello`), and `Pagination panel`
(`#/pagination`) — behind a hand-rolled hash router. `<HelloPanel
/>` and a placeholder `<PaginationPanel />` are mounted under
their respective routes; the landing view is a one-paragraph
index. Session 4 replaces the placeholder with the MUI X
DataGrid consumer. See `dev-log/pre-session3-home-page.md` for
the full rationale (hash routing chosen because the dev shell
deliberately avoids `react-router-dom`; the atoll host will own
routing when this shell becomes a federated module island).

### Form endpoints

`examples/seashell-island/spring-service/.../form/ShellFormController`
exposes the framework's six form endpoints plus a type-ahead
endpoint, all under `/api/seashell/form` and the
`SeaShellForm` OpenAPI tag. The path prefix is
`/api/seashell/form` (not `/api/seashell`) so the form
controller and the paginated-table controller can share
the `/api/seashell` namespace without path collisions.

| Verb | Path | Body in | Body out |
|------|------|---------|----------|
| Create | `POST /api/seashell/form` | `ShellForm` (id/version null) | `ShellForm` (echoed with server-assigned id+version) |
| Read | `GET /api/seashell/form/{id}` | — | `ShellForm` |
| Update | `PUT /api/seashell/form/{id}` | `ShellForm` (carries id+version) | `ShellForm` (echoed with new version) |
| Delete | `DELETE /api/seashell/form/{id}` | — | `204 No Content` (or 404) |
| Validate | `POST /api/seashell/form/validate` | `ShellForm` (partial OK) | `204 No Content` or `400 + form_validation` |
| Meta | `GET /api/seashell/form/meta` | — | `FormDefinition<ShellForm>` |
| Type-ahead | `GET /api/seashell/form/type-ahead?query=...&pageSize=...` | — | `TypeAheadResponse<BeachOption>` |

The form DTO is `com.archipelago.seashell.example.form.ShellForm`
(a record that `implements Versioned`); the form
metadata is `ShellFormMetadata.DEFINITION`; the service
tier is `ShellFormService`. The framework's
`FormExceptionHandler` (auto-discovered from
`com.archipelago.core.form.web` via component scan)
maps the five exception types to the `form_validation`
(400) and `form_conflict` (409) envelopes — no
per-consumer handler is needed.

The optimistic-locking round-trip is the critical path.
`ShellFormService.update` does an explicit
`form.getVersion().equals(entity.getVersion())` check
between `findById` and `save`; on mismatch it throws
`ObjectOptimisticLockingFailureException` (the
`FormExceptionHandler` maps that to a 409 +
`form_conflict` envelope). The service tier then
calls `entity.setVersion(form.getVersion())` to copy
the form's asserted version onto the entity — that
copy is the documented symmetry; the explicit check
is what actually fires the lock. Without the check,
a stale submission silently overwrites a concurrent
write. The IT in Session 3 (`ShellFormControllerIT`)
covers the path with a deterministic 200-then-409
sequence.

The form's type-ahead endpoint is the
`SeaShellFormService.getSeashellFormBeachTypeAhead`
method on the per-tag SDK; the metadata's
`typeAhead.endpoint` is `/api/seashell/form/type-ahead`.
A `BeachOption` is the `{id, name}` projection — not
the full `Beach` entity — so the form DTO doesn't carry
JPA columns the user never sees or edits.
### Authentication wiring (Session G Act 2 — landed 2026-11-05)

The seashell-island BFF + SPA are now fully wired against
the framework's auth aggregator (`:core:spring:authentication`
+ `…:google`) and the SPA-side equivalent
(`…:react:authentication` + `…:google`). The cross-tier
`clientId` resolution: the BFF reads
`archipelago.security.google.client-id` from
`application.yml` and serves it on `GET
/api/auth/google/config` (the framework's
`GoogleAuthenticationConfigurationController`); the SPA
calls the framework lib's typed wrapper
`getGoogleAuthConfig()` from
`archipelago-architecture-core-react-authentication-google`
at boot — nothing string-typed reaches TypeScript per the
master plan's slim-frontend rule.

- **BFF half (Session G Act 1, sealed)** — `SeashellSecurityConfig`
  binds the framework's `AuthenticationFilter` +
  `AuthenticationEntryPoint` (consumer code imports only
  from the SPI module, no `:google` leak); `permitAll(/)`
  allow-list covers `/actuator/health`, springdoc, and
  `/api/auth/google/config`; `/api/auth/**` + every other
  `/api/**` are `authenticated()`. The static-OpenAPI spec
  emitter's `controllerPackages` was extended with
  `com.archipelago.core.authentication.security` +
  `…google` so `/api/auth/me` (on the `auth` tag) +
  `/api/auth/google/config` (on the `google-auth-config`
  tag) appear in `build/openapi/openapi.yaml` (closes
  master-plan OQ #4).
- **SPA half (Session G Act 2, this commit)** — Phase 1
  `link:` deps on `…-core-react-authentication` +
  `-google` + `pnpmTest`/`test` alias Gradle tasks; Phase 2
  (b2) standalone-fallback chrome (`SignInShell` +
  `useStandaloneDetector` + `HomePage.tsx` `'signin'` route
  + bonus Landing-default fallback fix); Phase 3 `main.tsx`
  adoption of `getGoogleAuthConfig()` → `<GoogleAuthProvider>`
  mount → `<BearerMessageReceiver>` (apex allow-list in
  iframe-mode per Step 6-B; empty in standalone-mode per the
  Session F "safe no-op" semantics). 18 Vitest cases across
  4 suites; `pnpm run dev` boots a loadable dev shell.

See
[`dev-log/authentication/atoll-integration-session-g-act1-seashell-bff-authentication-wiring.md`](../dev-log/authentication/atoll-integration-session-g-act1-seashell-bff-authentication-wiring.md)
(BFF) +
[`dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md`](../dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md)
(SPA) + the new
[`react-ui/README.md`](./react-ui/README.md) (module-level
auth section). The next act is **G.3** — live cross-iframe
round-trip (out of agent scope; run manually with the
dev-proxy + both SPAs side-by-side).



## Running the tests

```bash
# Verifies the V1 + V2 migrations, the entity mapping, the @PrePersist
# callback, the UUIDv7 @Version (via UuidVersionJavaType), the auditing
# timestamps, and the basic JPA query path against a real Postgres.
./gradlew :examples:seashell-island:spring-service:test
```

**Requires Docker on the test host.** Testcontainers starts a
`postgres:16-alpine` container per test run, runs the Flyway
migrations against it, and tears the container down on completion.
On macOS, start Docker Desktop (or `colima start`) before running the
test. If the Docker daemon is not running, the test will fail with a
`DockerClientProviderStrategy: IllegalStateException` — this is an
environment issue, not a code issue.

The `:core:spring:pagination` library tests do **not** require Docker
and run on any host.

## Pagination endpoint IT

`ShellPaginationControllerIT` (in `src/test/java/.../shell/`) is a
`MockMvc` integration test that boots the example against the
Testcontainers Postgres and asserts the end-to-end wire shape of
`POST /api/seashell/page`. Three cases:

1. **`page_returnsExpectedSliceAndTotalCount`** — POSTs
   `{start: 10, pageSize: 5, sortBy: [species ASC]}` and asserts
   `items.size() == 5`, `totalCount == 100`, `start == 10`, and the
   first item's `species` matches the alphabetically-earliest
   species at row index 10 in the repository's ASC-sorted
   distinct-species list. The first-item assertion is derived from
   the seeded dataset, so the test is robust to Postgres' internal
   row layout.
2. **`page_withFilterCriteria_doesNotBreakQuery`** — POSTs the same
   request with one `FilterCriteria` (EQUALS on `color`) and
   asserts the empty-wiring path (filters are not yet wired to the
   JPQL — see "Out of scope" in
   `dev-log/pagination-end-to-end-plan.md`) still returns 5 items
   and `totalCount == 100`.
3. **`page_withInvalidPageSize_returns400`** — POSTs `pageSize: 0`
   and asserts the response is HTTP 400 (the
   `PaginationValidationException` flow, mapped by
   `PaginationExceptionHandler` to `400 Bad Request`).

The IT seeds its own deterministic 100-shell dataset (1 beach × 100
shells, species `Species-000` through `Species-099`) so the
assertions are independent of Faker's randomness. The test profile
(`@ActiveProfiles("test")`) excludes `MockDataSeeder` — the
`@Profile("!test") @Component` that seeds 10 × 10 shells on
`ApplicationReadyEvent` — so the production seed path is not
racing with the test setup.

## Local Postgres (docker compose)

For running the spring-service against a real Postgres without
Testcontainers (e.g. when iterating with `./gradlew ... :bootRun`),
start the included `docker-compose.yaml`:

```bash
cd examples/seashell-island
docker compose up -d            # start on localhost:5432
# ... ./gradlew :examples:seashell-island:spring-service:bootRun ...
docker compose down             # stop (keeps data in named volume)
docker compose down -v          # stop + drop the named volume
```

The compose defaults (`postgres` / `postgres` /
`seashell_island_example` on port `5432`) match
`spring-service/src/main/resources/application.yml` exactly, so
`bootRun` connects with no `POSTGRES_*` env-var overrides. The
integration tests above still use Testcontainers and do not touch
this compose service.

## Hosted by pacific-atoll

As of Sessions I → K.1 → L (2026-10-19;
see [`dev-log/atoll/atoll-data-driven-shell-extraction-plan.md`](../dev-log/atoll/atoll-data-driven-shell-extraction-plan.md)),
seashell-island is hosted by pacific-atoll via the
**iframe-mount seam**. Pacific-atoll's atoll BFF serves
`GET /api/atoll/remotes` listing the islands it hosts;
pacific-atoll's `<AtollIslandsRouter>` reads the manifest
and renders seashell-island inside a
[`<IslandMount>`](../core/react/atoll/src/IslandMount.tsx)
with `baseUrl` pointing at this island's SPA (`http://localhost:5173/`
in dev). Seashell-island runs its own hash router
(`useHashRoute`) inside the iframe; the iframe `sandbox`
tokens (`['allow-scripts', 'allow-same-origin']`) isolate
the iframe-document from pacific-atoll's pathname space.

- **Standalone dev mode still works** — `pnpm run dev` from
  this directory serves the example's UI at
  `http://localhost:5173/` exactly as before.
- **Pacific-atoll's manifest entry** — pacific-atoll's
  BFF `application.yml` declares the island with
  `id: seashellIsland`, `baseUrl: http://localhost:5173/`,
  `path-prefix: /seashell/<...>`. See
  [`examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml`](../pacific-atoll/atoll-spring-service/src/main/resources/application.yml).
- **Iframe sandbox is the security boundary**, not a
  `federationShared` singleton map. Each side pins
  its own React / MUI versions independently; the
  iframe isolates the two React copies. (Pre-pivot, the
  Module Federation runtime pinned one React version via
  `federationShared`; after Session L removed the
  MF scaffold from `ScaffoldIslandPlugin`, that
  coordination cost is gone.)
- **Hash router stays scoped inside the iframe.**
  Seashell-island's hand-rolled `useHashRoute` keeps
  managing `window.location.hash`; pacific-atoll's
  `<BrowserRouter>` owns its URL pathname inside the
  atoll. The two routers manage disjoint URL spaces,
  so they coexist without conflict.

To run side-by-side with pacific-atoll:

```bash
# Terminal 1
./gradlew :examples:seashell-island:react-ui:pnpmDev
#   → http://localhost:5173/             (seashell-island standalone)

# Terminal 2
./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun --args='--server.port=8090'
./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmDev
#   → http://localhost:5174/   (pacific-atoll host)
#   → http://localhost:8090/api/atoll/remotes
#           returns [{id: 'seashellIsland', baseUrl: 'http://localhost:5173/', label: 'Seashell island', pathPrefix: '/seashell'}]
#   → http://localhost:5174/seashell/* mounts seashell-island in an <iframe src="http://localhost:5173/">
```
