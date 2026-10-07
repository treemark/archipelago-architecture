# Atoll revisited — fundamentals refresh (pre-implementation)

## Summary

This session revisits the atoll fundamentals before any code lands for
the "atoll consumes the pagination example as a sub-island" work. Atoll
has not been visited since its initial scaffolding
(`dev-log/atoll/atoll-scaffolding.md`); several pieces of the foundation
it depends on have moved since then, and the atoll-side README and
decisions log have rotted. This file is the reconciliation pass —
markdown only, no code — that sets the terms for the three follow-up
sessions (A: atoll host shell MVP, B: pagination example as MF remote,
C: cross-island remote discovery wired end-to-end).

The session picks up where the auth work's Session 2
(`dev-log/authentication/authentication-pagination-integration-plan.md`)
deliberately deferred: that plan picked the pagination example over
atoll for the first end-to-end auth integration because atoll was
"commented out in `settings.gradle`" and not a running service. The
auth integration is now substantially complete in the example. This
session is the atoll-side counterpart — it doesn't add auth, but it
lays the routing and federation groundwork that the eventual
`AuthProvider`-on-the-shell session will plug into.

## What has moved since atoll was scaffolded

Five pieces of the foundation atoll depends on have changed since the
scaffolding session. The reconciliation matters because every one of
them affects either the atoll README's accuracy, the contracts the
host will rely on, or both.

1. **`core/spring/authentication` and `:google` landed.** The
   provider-agnostic auth aggregator (`authentication-foundation-plan.md`)
   and the first provider sibling are built and tested in isolation;
   the pagination example's BFF consumes both via the integration plan.
   Atoll today has **no auth wiring** — neither on the BFF nor on the
   SPA side. The follow-up auth-on-the-shell session will land this,
   but it requires the routing groundwork this session defines.

2. **The `react-typescript-client` SDK generator landed.** The
   `openapi-fetch` + `openapi-react-query` runtime pattern is
   established; the pagination example uses it. Atoll's
   `atoll-react-ui/package.json` references the generator but the
   `src/api/generated/` directory is empty — there is no BFF endpoint
   to generate a client from. Session A adds a placeholder BFF
   controller so the generated client has at least one method to
   demonstrate.

3. **The "framework, not an application" rule was sharpened.** The
   pagination example's README, the auth foundation's README, and the
   open-questions file all reinforce the same rule: `core/` and
   `atoll/` ship patterns and reference implementations, not
   product-specific code. Anything that smells like a feature lives
   in `examples/<x>/` or in a downstream consumer repo. This matters
   for atoll because the temptation is to add concrete "shell
   business logic" — current user lookup, alert composition,
   permission checks — to `atoll-spring-lib` or `atoll-react-lib`.
   The rule says: no. Those libs ship the *shape* of a current-user
   lookup, not its implementation. The implementation lives in the
   island that needs it.

4. **Cross-island React consumption is registry-driven.** Q14 of the
   open-questions file closed this: `atoll-react-ui` consumes
   `@archipelago/core-react-lib` from GitHub Packages (npm), not as
   `workspace:*`. The atoll scaffolding reflects this
   (`package.json` declares `@treemark/core-react-lib`). The
   pagination example, in contrast, is consumed via pnpm
   `link:` references because it's a same-repo example. Session B
   needs to be explicit about whether the example's federation
   boundary publishes to npm (registry) or stays as a local MF
   remote (dev convenience). The atoll fundamentals-revisit
   recommends the latter.

5. **Vite + `@module-federation/vite` is locked in.** Open Question
   #1 was settled during scaffolding. The atoll README still says
   "via Webpack Module Federation" on line 11; this is rotted text
   and the follow-up sessions should not inherit it. The atoll
   README is left untouched in this markdown pass to keep the
   change set small, but Session A's plan flags it for correction.

## The atoll boundary today

Restated from `documentation/architecture/fundamentals.md` §"Core as
the Foundational Library Island" and `atoll/README.md`. The
framework-not-application rule applies with one twist for atoll:
atoll *is* a complete island in its own right, but the island's
purpose is to be the **shell** — the host into which other islands
mount. Atoll ships:

- The host SPA shell (`atoll-react-ui`): a real deployable MF host
  with chrome, routing, and a route registry. It owns the master
  navigation, the alert strip, and the brand surface.
- The host BFF (`atoll-spring-service`): a Spring Boot service that
  exposes **only shell-frame concerns** — current user, shell-level
  permissions, alert composition, and the remote-discovery endpoint.
  It does **not** own business logic; that's the job of each
  island's own BFF.
- The shell-only React library (`atoll-react-lib`): shared shell
  components (chrome pieces, route registry types, federation
  helpers). Not consumed by other islands.
- The shell-only Spring library (`atoll-spring-lib`): shared shell
  backend utilities (alert composition helpers, current-user
  resolution). Not consumed by other islands.
- The IaC stack (`atoll-pulumi` and `atoll-pulumi-lib`): the AWS
  infrastructure that hosts the shell SPA and BFF. This is the
  layer where the remote-discovery SSM parameter (Open Question
  #2 answer, see below) lives.

Atoll does **not** ship: business logic, product-specific routes,
island-internal UI, RBAC rules beyond the shell's own frame, or any
reference to a specific provider's data shape (Google, Auth0, etc.).

## The router contract

`react-router-dom` v6 is the host's router. Rationale:

- The atoll scaffolding already chose the broader Vite +
  `@module-federation/vite` stack; `react-router-dom` is the
  conventional pairing and is documented in the frontend
  architecture doc implicitly (every "host" example in the
  `@module-federation/vite` docs uses it).
- The pagination example keeps its hand-rolled hash router. That is
  a *deliberate dev-shell convenience* (see
  `examples/pagination/react-ui/src/HomePage.tsx` docstring); it is
  not a framework constraint. Atoll is the production-shaped shell
  and gets the production-shaped router.
- `react-router-dom` v6 has the cleanest Suspense + lazy-loading
  story, which matters because every remote mount is async.

The host owns the URL space **above** the federation boundary.
Concretely:

- The host's `<BrowserRouter>` reads `window.location.pathname` and
  renders the matching route from the `RouteRegistry`.
- Inside a federation boundary (a mounted island), the island is
  free to use whatever router it likes. Session B's plan
  documents the recommendation that islands keep their own
  internal router scoped to the federation boundary.
- The two routers coexist because they manage disjoint URL spaces:
  the host owns the path segment (`/pagination`, `/settings`,
  `/`), and the island owns anything below that point
  (`/pagination/...` → host, `#/foo` → island's hash router).

## The federation contract

The frontend architecture doc's "Conventions Agents and Island
Authors Must Follow" (lines 402–410) is aspirational today; Session A
makes it operational. Three rules, all non-negotiable:

1. **`federationShared` lives in exactly one place.** Today that's
   `atoll/atoll-react-ui/vite.config.ts`. Tomorrow (a follow-up
   session, tracked as Open Question #15) it moves to
   `core/core-react-lib`. Until that session lands, the atoll
   vite.config.ts IS the canonical source. Any island that wants
   to add a singleton MUST add it here, not in its own vite
   config. The cost of duplicating the map is silent: each island
   ships its own React copy, and the host renders with one
   island's React while the islands render with another, and hooks
   violations happen at runtime in production.

2. **`react`, `react-dom`, and every shared package is
   `singleton: true`.** A duplicate React instance is the
   canonical MF footgun. The federation-shared map pins these as
   singletons at construction time; runtime errors from
   mismatches are caught at the federation boundary, not in
   production.

3. **Every island exposes a single named entry.** The host-side
   `RouteRegistry` references `{ remoteName: 'paginationExample',
   exposedModule: './HomePage' }`. The island side declares
   `exposes: { './HomePage': './src/HomePage.tsx' }` and nothing
   else at this session. (Future sessions can add more exposed
   modules, but the rule is that every exposed module is a
   deliberate, named surface.)

## The mount contract

Every island is opaque to the host beyond its declared exposed
modules. Concretely:

- The host never imports the island's source code.
- The host never reaches into the island's package.json.
- The host resolves `{remoteName, exposedModule}` at runtime via
  `loadRemote(...)` from `@module-federation/runtime`. (Not a
  build-time `import()` — that would make the host depend on the
  island at build time, defeating operational independence.)
- The host wraps the resolved module in `<Suspense>` and an error
  boundary. While the module is loading, the host renders a
  skeleton. If loading fails, the host renders a "Couldn't load
  this island" surface with a retry button. (The chrome stays
  visible so the user can navigate elsewhere.)

The mount contract has one deliberate hole: the **shared deps**
mentioned above. The host's `federationShared` is the contract the
island's `vite.config.ts` MUST agree with. If they disagree, the
island ships its own React and the host crashes at the federation
boundary.

## The remote-discovery contract — closing Open Question #2

Two sources of remote URLs, read at host boot, typed the same way:

1. **Dev fallback: `remotes.json`.** A checked-in file at
   `atoll/atoll-react-ui/remotes.json` listing
   `{ name, url, scope }` for each island wired in dev. The file
   is committed and visible in PR diffs, so onboarding a new
   island is a one-line PR. The file is read at host boot via
   `import.meta.glob` or a top-level `import` (Vite inlines
   JSON imports at build time).

2. **Production: BFF-mediated SSM lookup.** The host's first
   render fetches `GET /api/shell/remotes` from the atoll BFF.
   The BFF reads
   `/archipelago/${environment}/islands/${islandName}/remoteEntryUrl`
   from AWS SSM Parameter Store at startup (with a TTL cache so
   production reads aren't billed per request). The response
   shape is the same `{ name, url, scope }[]` as `remotes.json`.

Both sources populate the same `RemoteRegistry` in the host's
runtime. `RemoteRegistry` is the source of truth for "what islands
does this host know about"; `RouteRegistry` references
`RemoteRegistry` entries by name.

**Why both, not just one:** the dev file is fast (no network) and
visible (one-line PR per island). The production lookup is
decoupled (a new island's Pulumi stack publishes its URL, and the
shell picks it up without a rebuild). Trying to use just the SSM
lookup in dev breaks offline development. Trying to use just the
file in production defeats operational independence. Both ships.

**Status:** Open Question #2 is closed by this answer.

## What this session does NOT decide

- **Auth flows on the shell.** The session that lands the
  redirect-and-return-to flow on Atoll is a separate one; it
  consumes the routing groundwork this session defines. The auth
  design (in the previous plan-mode exchange) stands: SPA-side
  redirect via `AuthProvider.handleUnauthorized`, `history.state`
  + `sessionStorage` fallback, `safeReturnTo` helper. None of that
  changes; what changes is its location (host, not example).
- **`federationShared` extraction to `core/core-react-lib`.** Tracked
  as Open Question #15; deferred.
- **Nx workspace location.** Open Question #3; deferred.
- **Atoll README rewrite.** The atoll README still says "Webpack
  Module Federation" on line 11. This is rotted. A separate,
  small session should correct it. The new dev-log files
  reference the corrected intent; the README itself waits.
- **Static OpenAPI regeneration against the auth filter chain.**
  Tracked in `authentication-pagination-integration-plan.md` §"Key
  risks" #5; deferred.

## Why the atoll auth session will be different from the example auth session

The example's Session D wired `AuthProvider` *inside the example*
because the example had no host — its `main.tsx` mounted the
provider tree directly. The shell's auth session will wire
`AuthProvider` *above* the federation boundary — `main.tsx` mounts
it once, every mounted island inherits the Bearer-injection
middleware through the shared `openapi-fetch` client. This is
strictly better: islands don't repeat the wiring, and a future
`:core:react:authentication` lib has one consumer (the shell), not
N consumers.

The example's auth wiring stays as a reference for "what an island
looks like when it ships its own auth" — useful for islands that
want to bypass the shell for development. The shell's wiring is the
production path.

## Recommended next steps

- Sessions A and B land as separate act-mode sessions, one per
  plan file (`atoll-host-shell-mvp-plan.md` and
  `atoll-pagination-federation-plan.md`).
- Session C wires remote discovery end-to-end (dev `remotes.json`
  + BFF-mediated SSM lookup) and is a Session A prerequisite
  *only in production*; the dev path works without it.
- After Sessions A–C land, the atoll auth session can consume the
  routing groundwork. The auth session is itself a multi-session
  plan (foundation reuse from the example session, plus the
  redirect/return-to work sketched in earlier plan-mode).
- `atoll/README.md` gets a Webpack→Vite correction in the same
  session that touches it next (likely Session A, since Session A
  reads it).
- Open Question #15 (`federationShared` extraction) is picked up
  after atoll has a second consumer of the map (which Sessions A
  and B together provide).

## READMEs scanned (AGENTS.md §3 plan field, mandatory)

For every directory whose docs this session touches:

- `dev-log/` — `README.md` (full, in context from prior session).
- `dev-log/atoll/` — `README.md` (full, in context this session).
- `/` (repo root) — `README.md` (full, in context from prior session),
  `AGENTS.md` (full, in context from prior session).
- `documentation/architecture/` — `README.md` (in context from
  prior session). `fundamentals.md`, `overview.md`, `patterns.md`,
  and `archipelago-frontend-architecture.md` all read in full this
  session.
- `documentation/` — `README.md` (in context from prior session).
- `documentation/development/` — `README.md` (in context from prior
  session).
- `atoll/` — `README.md` (full, in context this session). No other
  README in this dir. The atoll README itself is rotted (line 11
  says "via Webpack Module Federation"); it is intentionally NOT
  modified by this markdown pass to keep the change set small.
- `atoll/atoll-react-ui/`, `atoll/atoll-react-lib/`,
  `atoll/atoll-spring-service/`, `atoll/atoll-spring-lib/`,
  `atoll/atoll-pulumi/`, `atoll/atoll-pulumi-lib/` — none have
  README files.
- `core/` — no `README.md` (verified previously).
- `core/spring/authentication/` — `README.md` (in context this
  session).
- `examples/pagination/` — `README.md` (in context from prior
  session). `examples/pagination/react-ui/` and
  `examples/pagination/spring-service/` have no README files
  (the spring-service has a README in context from prior session).

No file's content was truncated by the read tool during this
session. Every plan file written in this session is well under the
16 KB edit-tool limit (verified by `wc -l` between inserts).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/atoll-fundamentals-revisited.md` | 2026-09-23 17:50 | New: markdown-only fundamentals refresh. Reconciles the atoll world with the auth foundation, the SDK generator, the framework-not-application rule, and the registry-driven React consumption. Defines the router, federation, mount, and remote-discovery contracts. Closes Open Question #2 (cross-island remote discovery) with a dev `remotes.json` + production BFF-mediated SSM lookup. Does not modify any code, Gradle, or `package.json`. |
| `dev-log/atoll/atoll-host-shell-mvp-plan.md` | 2026-09-23 17:50 | New: Session A plan. Atoll SPA gets `react-router-dom` v6, a `<RemoteMount>` runtime resolver, a `RouteRegistry`, a placeholder BFF `MeController`, a generated-API client demo, and a `remotes.json` wired to the pagination example's federation manifest. Atoll README's "Webpack MF" line flagged for correction. |
| `dev-log/atoll/atoll-pagination-federation-plan.md` | 2026-09-23 17:50 | New: Session B plan. The pagination example becomes an MF remote: adds `@module-federation/vite`, declares `exposes: { './HomePage': ... }`, adds `src/module-entry.ts`, recommends keeping the example's hash router scoped inside the federation boundary. Dev path only — no npm publish in this session. |
| `dev-log/atoll/atoll-scaffolding.md` | 2026-09-23 17:50 | Append a "Subsequent decisions" pointer section referencing the three new files. Historical record stays; new content is pointers. |
| `dev-log/atoll/atoll-open-questions.md` | 2026-09-23 17:50 | Close Q2 (cross-island remote discovery) with the dev `remotes.json` + BFF-mediated SSM answer. Add new Q15 (`federationShared` extraction to `core/core-react-lib`). Q1, Q3, Q7, Q14 unchanged. |
| `dev-log/atoll/README.md` | 2026-09-23 17:50 | Append a chronology entry for this session. |

---

## Terminology pass (2026-09-23)

The body of this file (lines 1–end) was written before the
terminology shift documented in
`dev-log/atoll/atoll-terminology-and-restructure-plan.md`.
This section is a translation layer so a reader who hits this
file doesn't have to reverse-engineer the old terminology.

**Where this file says "atoll," read "the concrete atoll at
`examples/pacific-atoll/`"** (after Session 3's directory
move). Where it says "atoll is the production-shaped shell,"
read "the concrete atoll at `examples/pacific-atoll/` is the
production-shaped concrete atoll." Where it says
"Atoll today has no auth wiring," read "The concrete atoll at
`examples/pacific-atoll/` (after Session 3) has no auth
wiring."

**Where this file references `atoll/atoll-react-ui/`, read
`examples/pacific-atoll/atoll-react-ui/`** (after Session 3).

**Where this file references `examples/pagination/`, read
`examples/seashell-island/`** (after Session 2's directory
move).

**The contracts this file defines — router, federation, mount,
remote-discovery — are unchanged by the terminology shift.**
The contracts are independent of where the things live in the
directory tree. What changes is the names and the locations.

**What survives the terminology shift:** the four-contract
framing (router, federation, mount, remote-discovery), the
Open Question #2 answer (dev `remotes.json` + BFF-mediated
SSM lookup), and the recommendation to land Sessions A, B, C
before auth flows.

**What is superseded:** the assumption that "atoll = a single
shell SPA at the repo root." Under the new terminology, "atoll
= a deployment unit that hosts multiple islands." The concrete
atoll that the body of this file describes is pacific-atoll,
not "the atoll directory at root."

For the up-to-date contracts and Session A/B/C plans with
post-terminology-shift paths, see the rewritten versions in
Session 3's act-mode work (which references this file as
historical record but updates the path language throughout).
