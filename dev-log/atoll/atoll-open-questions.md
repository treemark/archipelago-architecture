# Atoll Open Questions

Open questions raised during the atoll scaffolding session that need decisions
before (or soon after) the next session starts. Each question includes context,
options, and what depends on the answer.

## 1. Bundler for the shell — **DECIDED**

**Answer:** Vite + `@module-federation/vite` (Option C).

**Why decided:** Matches `ScaffoldIslandPlugin.scaffoldReactUi` output, fastest
inner loop (sub-second HMR vs 5–15s Webpack cold start), MF 2.0 features
(hot remote reload, runtime plugins, type-safe contracts) are most valuable
in the host, modern browser floor (chrome 89+) is acceptable for 2026.

**Resolved in:** this session — frontend-architecture.md corrected, atoll
scaffolds with Vite. No follow-up needed.

---

## 2. Cross-island remote discovery — **CLOSED 2026-09-23**

**Question:** When the shell loads, how does it know each island's
`remoteEntry.js` URL? Two reasonable strategies:

- **A. Pulumi-exported SSM Parameter Store.** Each island's Pulumi stack
  publishes its `remoteEntry.js` URL under
  `/archipelago/${environment}/islands/${islandName}/remoteEntryUrl`. The
  shell reads these at deploy time (or at startup via a refresh task) and
  populates its `federation({ remotes })` config. This is the model
  `atoll/README.md` currently describes.
- **B. Static, manifest-driven config.** A `remotes.json` file checked into
  `atoll/atoll-react-ui/` lists `{ name, url, scope }` for each island.
  Updated as part of the island-onboarding process. Simpler, but couples
  the shell to the full list of islands at build time, which conflicts
  with the "operational independence" principle.

**Decision (closed 2026-09-23 in
`dev-log/atoll/atoll-fundamentals-revisited.md`):** both (A) and (B),
serving different environments.

- **Dev / local:** (B). A checked-in `atoll/atoll-react-ui/remotes.json`
  lists each island's `{ name, url, scope }`. Read at host boot via
  Vite's JSON import. Zero network, visible in PR diffs, one-line
  onboarding per island. **Terminology pass 2026-09-23:** under the
  new atoll-vs-island framing, the path becomes
  `examples/pacific-atoll/atoll-react-ui/remotes.json` after
  Session 3.
- **Production:** (A). The host's first render fetches
  `GET /api/shell/remotes` from the atoll BFF (the concrete
  pacific-atoll BFF after Session 3). The BFF reads
  `/archipelago/${environment}/islands/${islandName}/remoteEntryUrl`
  from SSM at startup (TTL-cached) and returns the same shape as
  `remotes.json`.

Both sources populate the same `RemoteRegistry` in the host's runtime;
`RouteRegistry` references `RemoteRegistry` entries by name. Session A
ships (B); Session C ships (A).

**Resolved in:** `dev-log/atoll/atoll-fundamentals-revisited.md`
§"The remote-discovery contract".

**Status (refreshed 2026-10-07):** the SPA-side dev/prod
split collapses onto a single BFF source per Session C
(see
[`pacific-atoll-session-C-bff-remote-discovery.md`](pacific-atoll-session-C-bff-remote-discovery.md)).
The dev `remotes.json` is removed; both `<AtollMenu />`
and `<RemoteMount>` read the BFF's `GET /api/atoll/remotes`
endpoint via the shared `islands.ts` loader. The
production SSM Path (the YAML binder → SSM Parameter Store
swap) is the only remaining Q2 arm and is a follow-up
session — it changes the BFF's data source, not the SPA's
contract.

---

## 3. Nx workspace location — **RESOLVED 2026-10-07 (status quo confirmed)**

**Question (as raised 2026-07):** Where does the Nx
workspace for the frontend monorepo live? Two options
from the pre-restructure frontend doc:

- **A. Standalone Nx workspace rooted at `atoll/atoll-react-ui`.**
  Each island's `react-ui` becomes a sibling Nx app,
  but the workspace root lives in the atoll submodule.
- **B. Top-level `nx/` directory** at the repo root,
  containing all islands' UIs (and the shell).
  Recommended by the (then-current) frontend doc.

**Why the question was stale:** the question was
written before the 2026-09-23 atoll-vs-island
terminology shift and the 2026-10-07 pacific-atoll
sessions. The path references (`atoll/atoll-react-ui`,
`core/core-react-lib`) no longer exist; the
"shell as a single SPA" mental model was replaced by
"an atoll hosts a federation of islands."

**What the 2026-10-07 audit found:** the in-repo
frontend layout is **already a working per-module
pnpm-workspace topology**, just not named as one.
Each React module is its own self-contained pnpm
workspace — its own `package.json`, its own
`pnpm-lock.yaml`, and its own `node_modules/`:

- `core/react/{form,pagination,routing,atoll}/` —
  4 sibling modules, each a complete pnpm project.
- `examples/seashell-island/react-ui/` and
  `examples/pacific-atoll/atoll-react-ui/` — each a
  complete pnpm project.

Cross-module dependencies use pnpm's **`link:`
protocol** (`examples/pacific-atoll/atoll-react-ui/package.json`
declares
`"archipelago-architecture-core-react-atoll": "link:../../../core/react/atoll"`,
which symlinks the consumer's `node_modules/` entry
back to the producer's source directory). There is
**no top-level pnpm-workspace aggregator** that pulls
all of these together — Gradle orchestrates each
module's pnpm build independently via
`./gradlew :core:react:atoll:buildReactLib`,
`./gradlew :examples:pacific-atoll:atoll-react-ui:buildReact`,
etc.

**Decision (status quo confirmed):**

- **The per-module pnpm-workspace topology stays.**
  It is the simplest viable topology at the current
  scale (4 shared libs + 2 react-ui modules), it
  matches the framework's "each module is a
  self-contained pnpm project" pattern that
  external implementors can adopt verbatim, and
  it has zero overhead compared to Nx for what we
  actually do today.
- **The framework's stance is workspace-agnostic.**
  External implementors may use Nx, pnpm workspaces,
  yarn workspaces, npm workspaces, or no workspace
  aggregator at all; the `archipelago.*` plugins
  produce a self-contained module regardless.
  The in-repo choice sets no precedent for
  external implementors.
- **Nx is documented as considered-and-rejected at
  this scale.** Nx would add an orchestrator on
  top of Gradle; we have one orchestrator already
  (Gradle) and one package manager (pnpm). Adding
  Nx would mean two orchestrators coordinating,
  which is complexity without payoff at the current
  project count.

**Triggers that would reopen this question:**

1. The shared-lib count exceeds ~15 JS projects
   and CI rebuild time becomes a bottleneck (Nx's
   task caching and affected-only builds would
   pay back).
2. Hand-scaffolding new `examples/<island>/react-ui/`
   modules becomes painful enough that codegen
   (Nx generators, or a hand-rolled alternative)
   would pay for itself.
3. Cross-package boundary enforcement (Q16) needs
   to be mechanical; Nx tags + lint rules would
   replace the current `grep` check.

**Resolved in:**
[`dev-log/atoll/pacific-atoll-doc-housekeeping-session.md`](pacific-atoll-doc-housekeeping-session.md)
— the 2026-10-07 housekeeping session that
refreshed this question against the post-restructure
state and confirmed the per-module pnpm-workspace
pattern as the in-repo decision.

---


## 4. Auth source for the shell BFF

**Question:** Where does `getCurrentUser` / `getPermissions` resolve
identity from?

- **A. JWT forwarded by the shell.** Shell receives an access token (from
  an external IdP via OAuth/OIDC), includes it as `Authorization: Bearer …`
  on calls to the BFF, BFF validates the signature and extracts claims.
  Cleanest separation; BFF has no session state.
- **B. Session cookie read by the BFF.** Browser sends a session cookie,
  BFF resolves it to a user via a session store. Simpler if islands also
  need server-rendered pages, but couples shell and BFF to cookie semantics.
- **C. Delegated to a future auth island.** A separate `auth` island
  exposes `getCurrentUser` as a remote, and `atoll-spring-service`
  proxies to it. Most decoupled, but introduces a runtime dependency on
  auth-island availability, which conflicts with operational independence.

**Current state:** `CurrentUserController.me()` returns a hard-coded
`CurrentUserDto("placeholder", "Placeholder User", null)`. Same for
`PermissionsController` and `AlertsController`. Nothing is wired to a real
auth source.

**Why it matters:** the BFF is illustrative today but needs to become
real before the shell can render anything user-specific. (A) is the
best fit for a stateless BFF (consistent with `archipelago-architecture`
principles of operational independence), but requires picking an IdP.

**Owner:** TBD. Defer until a real consumer island needs user context.

---

## 5. Should `archipelago.shell` be a dedicated convention plugin?

**Question:** Today, `atoll-react-ui/build.gradle` just applies
`archipelago.react-container`. The shell-specific concerns — MF host
configuration, the chrome-only React component conventions, the SSM-driven
remote resolution — are either inline in the `vite.config.ts` or not yet
implemented.

A dedicated `archipelago.shell` convention plugin would centralize these
concerns, mirror the pattern set by `ScaffoldIslandPlugin` /
`ReactContainerPlugin`, and make the shell's role explicit in the
plugin taxonomy.

**Pros:** clearer separation between generic react-container and the
shell role; future shells (e.g. admin shell, marketing shell) can
scaffold with the same plugin; one place to evolve the chrome
conventions.

**Cons:** yet another plugin to maintain; needs at least one other
shell consumer to justify; overlaps somewhat with the
`federation-shared-config` library work.

**Recommendation:** defer until either (a) a second shell is needed, or
(b) the shell-specific config grows past what fits cleanly in
`vite.config.ts`.

---

## 6. Missing `archipelago/pulumi-lib` plugin

**Question:** `PulumiPlugin.groovy` (the only file under
`build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/`) is used
for both the `pulumi` and the `pulumi-lib` plugin IDs, because there's
no separate `PulumiLibPlugin.groovy`. Both `atoll-pulumi` and
`atoll-pulumi-lib` apply `id 'archipelago.pulumi'`.

The architecture doc (`fundamentals.md` line 43–44) and the patterns
doc (`patterns.md` line 37) both call out `archipelago/pulumi-lib` as
a distinct tier, but no plugin code exists for it.

**Recommendation:** add a `PulumiLibPlugin` that mirrors
`ReactLibPlugin` / `SpringLibPlugin` — `plugins.apply('java-library')`,
version + artifact name configuration, no `plugins.apply('com.pulumi:pulumi')`
unless the lib actually defines Pulumi components. Then `atoll-pulumi-lib`
can apply the proper ID.

**Owner:** TBD. Small refactor, no behavior change for existing
consumers.

---

## 7. NPM→pnpm task names in `ReactContainerPlugin`

**Question:** Line 32 of `ReactContainerPlugin` still has
`dependsOn 'npm_install', 'npm_run_build'`. The plugin now configures
pnpm (after this session's fix), so the task names should be pnpm-aware:
`pnpmInstall` and a pnpm-script-driven build invocation.

This was flagged as a follow-up in this session but not changed.

**Why it matters:** `./gradlew :atoll:atoll-react-ui:buildReact` will
fail because the `npm_*` tasks don't exist on a pnpm-configured
project. The Vite + pnpm toolchain needs a different wiring.

**Recommendation:** either change to `pnpmInstall` + a `PnpmTask`
calling `pnpm run build`, or add a `archipelago.shell` plugin (per
question 5) that owns the shell-specific task wiring.

---

## 8. ProjectBuilder smoke tests for convention plugins

**Question:** Both `ReactContainerPlugin` and `SpringServicePlugin`
have no unit tests. Both had latent bugs (missing transitive plugin
exposure, wrong plugin ID) that surfaced only when `atoll-react-ui` and
`atoll-spring-service` actually applied them. This is the second
plugin-class bug found in one session — there's clearly a gap.

**Recommendation:** add a `ProjectBuilder`-based test in
`build-plugin/src/test/groovy/com/archipelago/plugins/.../` for every
convention plugin. Each test should:
1. Apply the plugin to a `ProjectBuilder.builder().build()`.
2. Assert that the expected `api`/`implementation` dependencies show
   up on the project.
3. Assert that the plugin's tasks (e.g. `buildReact`, `bootJar`,
   `generateOpenApiSpec`) are registered.

This catches the entire class of "missing transitive plugin" bugs at
CI time instead of at first-consumer-apply time.

**Owner:** TBD. Small task, high value.

---

## 9. `build-plugin/README.md` plugin table is stale

**Question:** `build-plugin/README.md` line 33–40 lists only 5 plugin
IDs (`archipelago.island`, `archipelago.react-lib`, `archipelago.spring-lib`,
`archipelago.pulumi`, `archipelago.scaffold-island`) and misses
`archipelago.react-container`, `archipelago.spring-service`. The
`patterns.md` doc at line 30 has a longer list (8 entries) that also
includes `archipelago.react-container` and `archipelago.spring-container`
(the latter still doesn't exist as a class). The two markdown sources
disagree, and both are out of sync with the actual Groovy classes
under `build-plugin/src/main/groovy/com/archipelago/plugins/`.

**Recommendation:** update `build-plugin/README.md`'s plugin table to
match the actual `gradlePlugin { plugins { … } }` block in
`build-plugin/build.gradle` (the source of truth). Note any
documented-but-not-implemented IDs as aspirational.

---

## 10. Two latent bugs found, audit for more

**Question:** This session found two latent bugs in convention plugins
that had no real consumers:
- `ReactContainerPlugin`: wrong plugin ID (`'node'` vs
  `'com.github.node-gradle.node'`)
- `SpringServicePlugin`: missing `api` exposure for Spring Boot plugin

The pattern: a plugin that calls `project.plugins.apply(X)` for an
external plugin ID requires either (a) `api` exposure of the artifact,
or (b) the consumer to apply `X` directly. Every other plugin needs
to be audited for the same pattern.

**Audit checklist:**
- [x] `ReactContainerPlugin` — fixed (plugin ID)
- [x] `SpringServicePlugin` — fixed (`api` exposure)
- [ ] `ReactLibPlugin` — uses `com.github.node-gradle.node`, which is
  on the classpath via `api` in `build-plugin/build.gradle` line 44.
  ✓ No fix needed.
- [ ] `SpringLibPlugin` — only does `plugins.apply('java-library')`
  (built-in). ✓ No fix needed.
- [ ] `PulumiPlugin` — only does `plugins.apply('java-library')`.
  ✓ No fix needed today, but if it grows to apply `com.pulumi:pulumi`
  then the consumer will need that artifact (likely via the existing
  `api 'com.pulumi:pulumi:1.17.0'` line in `build-plugin/build.gradle`
  line 36).
- [ ] `IslandPlugin` — only does `plugins.apply('base')`. ✓ No fix
  needed.
- [ ] `ScaffoldIslandPlugin` — applies `com.github.node-gradle.node`
  at the root project. Same classpath story as `ReactLibPlugin`. ✓
  No fix needed.
- [ ] `SamplePlugin` — trivial, no external plugins. ✓

**Recommendation:** run the full `ProjectBuilder` test suite
(question 8) and the result will populate the audit checklist
automatically.

---

## 11. Container image publishing for `archipelago.spring-service` and `archipelago.react-container` — **DEFERRED**

**Question:** Container modules (`atoll-spring-service`, `atoll-react-container` as a container) need to push their Docker images somewhere — ECR, GHCR, or another registry. The publishing work added in the 2026-07-30 session handles **library** publishing (Maven jars to GitHub Packages' Maven registry, npm tarballs to GitHub Packages' npm registry) but not **container image** publishing.

**Current state:**
- `ReactContainerPlugin.buildImage` is a placeholder task with no Dockerfile handling.
- `SpringServicePlugin` has no `buildImage` task at all (only `bootJar`).
- `dockerImageName` is computed by `PublishUtils.determineDockerImageName` and exposed as a project extension, but no task consumes it.

**Prior art:** `core-architecture-release-1.1.1/DCLIDockerPublishingPlugin.groovy` has a full implementation (`dockerBuild` → `dockerLoginToEcr` → `dockerPush` → `dockerCleanup`, AWS ECR auth via SSO or `aws ecr get-login-password`, optional `--build-arg NPM_AUTH_TOKEN` from a project-local `.npmrc`).

**Recommendation:** port `DCLIDockerPublishingPlugin` to a `archipelago.publish-container-ecr` (or similar registry-scoped) plugin. Apply it from `SpringServicePlugin` and `ReactContainerPlugin` (in addition to, not instead of, their library publish plugin if any). Mirror the property-driven `archipelago.publish.github-packages.*` pattern so the registry URL/credentials are not hardcoded.

**Owner:** TBD. Tracked separately from library publishing.

---

## 12. Parent POM / BOM for downstream consumers

**Question:** Downstream consumer repos (e.g. a separate archipelago-based monorepo) will want a single `dependencyManagement` import to pin all archipelago library versions at once. Today each library is published with its own `<groupId>:<artifactId>:<version>` coordinates, so consumers must declare every dependency's version individually.

**Recommendation:** create a parent POM (or BOM) module that:
1. Depends on every published library (`archipelago-architecture-core-spring-lib`, `…-core-react-lib`, `…-core-pulumi`, `…-atoll-spring-lib`, `…-atoll-react-lib`, etc.).
2. Pins all transitive dependency versions in its own `<dependencyManagement>` block.
3. Has a `mavenJava` publication of type `pom` so consumers can `<scope>import</scope>` it.

The current `build-plugin/build.gradle` could be the model (it already publishes a `pom` artifact alongside the `jar`).

**Owner:** TBD. Not blocking the current publishing work — consumers can pin versions manually for now.

---

## 13. Registry parity (Maven Central, npmjs, JitPack, …)

**Question:** The current `archipelago.publish-github-packages-maven` and `archipelago.publish-github-packages-npm` plugins are scoped to GitHub Packages. Other teams may want to publish to Maven Central, Sonatype OSS, the public npm registry, JitPack, a private Artifactory, etc. Each would need its own `archipelago.publish-<registry>-<format>` plugin.

**Convention locked in by this session:** plugins live in `build-plugin/src/main/groovy/com/archipelago/plugins/publish/<registry>/`, and the class is `Maven<Registry>PublishPlugin` or `Npm<Registry>PublishPlugin`. The subfolder convention is the public API for "what registries does the framework support out of the box" — a new team can add a `publish/artifactory/` plugin without forking.

**Recommendation:** when a real consumer needs a non-GitHub-Packages target, port the GitHub Packages plugins to the new registry following the same pattern. No code change required for the existing plugins.

**Owner:** TBD. Per-consumer.

---

## 14. Q3 follow-up: cross-island React consumption is now registry-driven — **CLOSED 2026-07-30**

The BFF→UI wiring in Q3 is fully end-to-end. The pnpm-workspace
issue (the downstream blocker of Q3) was resolved in
`dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md`.

**What was decided for the cross-island dep:** `atoll-react-ui`
now consumes `@archipelago/core-react-lib` as
`^0.0.1-main-SNAPSHOT` from GitHub Packages' npm registry, not as
a `workspace:*` reference. `core-react-lib` is a real published
library (its `package.json` and `tsconfig.json` were added in
this session). The consumer-side `.npmrc` in `atoll/atoll-react-ui/`
configures the `@archipelago` scope to point at GitHub Packages.

**Why this matters for Q2 (Nx workspace location):** if the team
later decides to relocate the frontend to a top-level `nx/`
directory, the pnpm-workspace question is moot — the dependency
is registry-resolved, not workspace-resolved. Q2's workspace
relocation work is unaffected by this resolution.

**Status:** closed.


---

## 15. Establish `core/react/atoll/` as the canonical home for atoll horizontal concerns

**Question (added 2026-09-23 in
`dev-log/atoll/atoll-fundamentals-revisited.md`,
reworded 2026-09-23 in
`dev-log/atoll/atoll-terminology-and-restructure-plan.md`):**
Today the canonical `federationShared` map lives in
`atoll/atoll-react-ui/vite.config.ts`. That works as long as the
concrete atoll is the only host. The moment a second consumer of
the same map appears (a second MF host, or a consumer island that
wants to ship its own singleton declarations), the map should
move to `core/react/atoll/` where any island or atoll can import it.

**Why it matters now:** Session A of the atoll-federation work
makes the rule operational ("`federationShared` lives in exactly
one place"). Under the new atoll-vs-island terminology, "one
place" is `core/react/atoll/` — the canonical home for atoll-
shaped React concerns (federation contracts, MF host chrome,
the shared `AuthProvider`-for-atolls). Session 3 creates the
placeholder; a follow-up session fills it with real content.

**Recommendation:** defer until the concrete atoll has a second
consumer of the map. Sessions A and B of the federation work
together provide that consumer (the pacific-atoll host + the
seashell-island example as a remote), so this question is
"pick-up-able" once both sessions land.

**Status: closed 2026-10-07.** `core/react/atoll/` lands
in this session (the combined Session 3 + Session 6 pass;
see
`dev-log/atoll/pacific-atoll-session-3-and-6-spa-concretion.md`).
The canonical `federationShared` map lives at
`core/react/atoll/src/federation-shared.ts` and is exposed
as a subpath export from the lib's `package.json`
(`./federation-shared`). Pacific-atoll imports the lib;
islands (when they land, e.g. Session B for seashell-island)
will import the same subpath. Q15's rule is now operational:
the canonical home is a single import, and any island or
atoll that wants to add a singleton MUST add it here, not
in its own `vite.config.ts`.

---

## 16. Consumer-isolation cleanup — **TRACKED 2026-09-23**

**Question:** Several `core/` source files (Javadoc, TSDoc,
inline source comments, test fixtures, READMEs) reference
`examples/pagination/...` directly. Under the
consumer-isolation principle (now documented in
`documentation/architecture/fundamentals.md` §"Functional
Organization"), this is a violation: a downstream consumer of
`core/spring/form` doesn't have `examples/seashell-island/` on
their classpath.

**Decision (tracked, not closed — pending Session 1):**
Session 1 (planned in
`dev-log/atoll/atoll-library-isolation-plan.md`) strips every
`examples/` reference from `core/` source and replaces it with
a self-sufficient, concept-only description. Acceptance
criterion: `grep -r 'examples/' core/` returns zero hits.

**Why it matters now:** the references are already wrong-by-
construction (they reference a directory a downstream consumer
doesn't have). They got into `core/` because the example was
the first consumer and the docs were written from the author's
perspective. The cleanup is mechanical and well-scoped.

**Status:** open. Lands in Session 1's act-mode execution.


## 17. Where the atoll manifest payload type lives — **CLOSED 2026-10-07 by Session 4**

**Question (raised in Session 4 plan-mode, decided
in Session 4 act-mode):** The cross-cutting atoll
manifest payload — a single POJO carrying the
URL, label, and other details needed by the front end
about each hosted island — could live in one of
three places:

- **Option A.** In `examples/pacific-atoll/atoll-spring-service/`
  as a pacific-atoll-internal type (couples the
  payload to the concrete atoll; breaks for a second
  atoll).
- **Option B.** In `core/spring/atoll/` as the
  atoll-shape cross-cutting type (mirrors the
  `core/spring/authentication/google/` consumer
  pattern).
- **Option C.** In a top-level `core/spring/web/`
  umbrella type (too broad — `atoll.*` is its own
  namespace).

**Decision (closed 2026-10-07 in
[`pacific-atoll-session-4-mount-seashell-island.md`](pacific-atoll-session-4-mount-seashell-island.md)):**
**Option B.** The `IslandDescriptor` record lives in
`core/spring/atoll/`; the `atoll.islands:` block in
the consumer's `application.yml` is the
per-consumer concretion. Mirrors the
`core/spring/authentication/google/` pattern (the
canonical auto-config + properties lib).

**Why this matters:** Q-§4 (Auth source for the
shell BFF) was the open question this session's
plan-mode discussion briefly cited; that citation
was incorrect — `atoll-open-questions.md` §4 is
"Auth source for the shell BFF", not a payload-type
question. The actual payload-type decision was a
new question raised in Session 4's plan-mode and
closed in the same session's act-mode. This entry
captures that retroactive capture. The session-of-
record's two `atoll-open-questions.md` §4
references (lines 19–27 and 221–226) were
corrected in this same wrapper pass to point at
this Q-17.

**Status: closed.**


## 18. SPA-consumed BFF URL namespace — `/api/atoll/*` vs `/api/shell/*`

**Question (raised in Session 4 act-mode):**
The session chose `/api/atoll/remotes` as the
SPA-consumed URL for the atoll manifest endpoint.
The pre-existing prose under `core/react/atoll/`
(types.ts:98, index.ts:38) and the v3 master plan's
prior chain (Session C of the atoll-federation
work; see
[`atoll-open-questions.md`](atoll-open-questions.md)
§2) document `/api/shell/remotes` for the same
purpose. Two reasonable positions:

- **A. Keep `/api/atoll/*`.** Aligns with the
  atoll-vs-island terminology (`atoll` namespace for
  atoll-shape cross-cutting concerns); `core/spring/atoll/`
  ships the endpoint under the `atoll.*` namespace
  already (cf. `AtollRemotesController.java` line 48:
  "open question ... will track whether to keep
  `/api/atoll/*` or revert to `/api/shell/*`").
- **B. Revert to `/api/shell/*`.** Aligns with the
  v3 master plan's original choice; the
  `core/react/atoll/` types reference is unchanged.

**Why it matters now:** the URL is part of the
SPA's public surface; once Session 7 (BFF consumes
BFF libs) adds `/api/atoll/me` and
`/api/atoll/configuration/*`, the URL choice
becomes the atoll's whole SPA→BFF contract. The
two namespaces also exist in the pre-existing
authentication surface (`/api/auth/**` per
`core/spring/authentication/`), which is the third
namespace the SPA consumes — the SPA side therefore
needs a clear convention.

**Recommendation:** keep `/api/atoll/*` (Option
A). The BFF runtime already uses `/api/atoll/*`
operationally (the `core/spring/atoll/` library's
auto-configured `AtollRemotesController` exposes
`/api/atoll/remotes`); Vite's dev server proxies
`/api` to the BFF on `:8090`; no env-switching is
needed in dev or production. The pre-2026-09-23
`/api/shell/*` references in `core/react/atoll/`
## 19. Federation runtime `getExports()` failure (RUNTIME-001) — **OPEN 2026-10-07**

**Question:** Despite the loader swap (Session C),
the federation chrome's correct `findRemote(name)`
resolution (Session C fix), and the host's correct
`init({ name, remotes, shared: federationSharedForRuntime })`
shape (Wrapper-pass-1 fix at 2026-10-07 23:00), the
click-through on `http://127.0.0.1:5174/seashell`
still surfaces `[ Federation Runtime ]: Failed to
get remoteEntry exports` (RUNTIME-001) with:

```
args: {"remoteName":"seashell",
"remoteEntryUrl":"http://localhost:5173/remoteEntry.js",
"remoteEntryKey":"seashell"}
```

This is the federation **runtime** layer below the
SPA loader — `@module-federation/runtime@0.6.16`'s
`getExports()` call is failing after the
remoteEntry.js is fetched.

**Why it matters now:** the click-through IS the
acceptance gate for Session C; the morning's
"Unknown remote" symptom and the Session C
loader-federation-races have both been removed.
The remaining layer is Vite + MF runtime integration
in dev mode. The production path
(`vite build`) is a known-good path per Session B's
dev-log: remoteEntry.js = 21.33 kB, fetch returns
200, `./HomePage` is exposed.

**Investigation directions** (from Session C's
Handoff section, in priority order):

1. **Browser hard refresh (Cmd+Shift+R / Ctrl+Shift+R).**
   Module Federation's runtime is module-scoped; the
   pre-fix instance (`init({ name, remotes })` without
   `shared`) may persist in the user's browser
   module graph under Vite's HMR. A hard refresh
   clears the state. If the symptom clears with a
   hard refresh, the root cause is HMR state, not a
   code defect.
2. **Inspect the remoteEntry.js output.**
   `curl http://localhost:5173/remoteEntry.js`.
   Look for the `get`/`init` exports; verify they
   reflect the `seashell` scope with shared
   `react`/`react-dom` singletons.
3. **Try production-mode federation.**
   `vite build` the seashell-side, serve the static
   output, test the federation click-through in
   production mode. If federation works in
   production but not dev, the dev-server
   pre-bundling is the cause (Vite + esbuild
   re-bundle breaks the federation runtime's
   expectations).
4. **Verify runtime version pinning.** Both host and
   island declare `@module-federation/runtime@0.6.x`;
   pnpm hoisting can shadow versions. A
   `find . -path '*pnpm*/+runtime@*'` ensures only
   one version is present.

**Status: open.** Picks up at the start of the next
session that touches the federation runtime.

(`src/types.ts:98`, `src/index.ts:38`) and
`vite.config.ts:9-11` are explicitly stale-by-
2026-09-23 terminology and were refreshed in the
same Session C pass.

**Status: closed 2026-10-07 by Session C.** See
[`pacific-atoll-session-C-bff-remote-discovery.md`](pacific-atoll-session-C-bff-remote-discovery.md).

