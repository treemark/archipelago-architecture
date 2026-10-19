# Pacific-atoll Session G — Vite pre-bundle `_jsx37 is not a function` + clean task (layer-4 RUNTIME-001 surface) — open 2026-10-19

## Status

In progress. Picks up where Session F left the
click-through broken at a NEW layer of the RUNTIME-001
family. Sessions C → D → E → F → G each closed a
distinct layer:

- **C**: BFF-driven `findRemote("seashellIsland")`
  resolution (the "Unknown remote" bug).
- **D**: split-MF-runtime-version (`host 0.6.x` vs
  `island-transitive 2.9.2`) — both sides now resolve
  `runtime@2.9.2`.
- **E**: `type: 'module'` on the host's
  `init({ remotes })` element — routes through
  `loadEsmEntry(...)` (dynamic `import()`) instead of
  `loadEntryScript(...)`.
- **F**: `exposedModule` bare-name form on the host-side
  `loadRemote('${scope}/${exposedModule}')` compose site.
- **G** (this session, in progress): the Vite pre-bundle
  cache — the layer-4 RUNTIME-001 surface, surfaced as
  `TypeError: _jsx37 is not a function` at the first render
  through a Module Federation boundary.

## What's already known

- The Chrome console now shows
  `chunk-B7VAMJ3U.js?v=04b6055f:903 Uncaught
  TypeError: _jsx37 is not a function`, with the stack
  pointing at `@mui_x-data-grid.js?v=088a0b46:20039:36` —
  exactly the layer-4 symptom (the host's pre-bundle
  chunk's stale `_jsx37` reference when Vite serves a
  chunk URL against an out-of-date `_metadata.json` pin).
- The host's `node_modules/.vite/deps/_metadata.json`
  has `browserHash: "04b6055f"`; the seashell's has
  `browserHash: "088a0b46"`. Each server's Vite serves
  its OWN `?v=<hash>` pin; the issue is the host's
  INTERNAL chunk that holds a slot binding (`_jsx37`)
  whose source chunk was rebuilt between the host's
  previous- and current-generation optimizeDeps runs.

## Root cause (this session's finding)

Vite's `optimizeDeps` mechanism assigns slot names
(`_jsx37 = jsx`, `_jsxs38 = jsxs`, `_jsxDEV39 = jsxDEV`)
during pre-bundling. The host's
`node_modules/.vite/deps/_metadata.json` pins each chunk
URL with a `?v=<browserHash>` query string. After a
`pnpm-lock.yaml` change (Sessions C and F's lockfile
edits both qualified), the browserHash rotated but the
chunk's IMPORT statements still reference the old pin
(`import { jsx as _jsx37 } from ".../react_jsx-runtime.js?v=04b6055f"`).
The chunk's `js` code holds `_jsx37(...)`; the binding
variable `_jsx37` is module-scope to the chunk; on the
next browser load, the import resolves to the rebuild's
chunk (which no longer exposes `_jsx37` if the chunk
hash table rolled forward), causing
`TypeError: _jsx37 is not a function` at the very
first render through a Module Federation boundary.

The host does NOT statically import `@mui/x-data-grid`
(or any MUI/emotion package) — its first-party source
(`src/`) imports only react, react-dom, react-router-dom,
`@module-federation/runtime`, and the two `link:` core
libs. The Vite optimizer reach-creeps into the
federation's lazy-load graph when the host's chunk
URLs are requested, and inadvertently picks up the
seashell's MUI chunk references for optimization,
which is how the host's `_jsx37` came to be associated
with the host's optimization in the first place.

## Fix (Step 0 — durable Gradle-level cache reset)

The user requested that `./gradlew clean` also wipe
Vite's pre-bundle cache, so re-freshing the cold-start
path is a single command rather than a manual
`rm -rf node_modules/.vite/deps`. Implementation:

- **New `build-plugin` support class**
  `com.archipelago.plugins.react.ReactViteDepsCacheSupport`
  (static helper `wipeViteDepsContents(File projectDir)`).
  Idempotent: missing `node_modules/`, `.vite/`, or
  `deps/` are no-ops. Mirrors the precedent set by
  `TypescriptClientSupport.wipeOutputDir(File)`.
- **`ReactContainerPlugin.apply()`** now registers a
  `cleanViteDepsCache` task eagerly. In `afterEvaluate`,
  the plugin finds-or-registers `clean` (same two-case
  logic as `TypescriptClientPlugin`):
  - if `BasePlugin` pre-applied — reuse existing
    `clean`, just add `dependsOn 'cleanViteDepsCache'`;
  - if no `BasePlugin` (the typical react-container /
    react-lib consumer) — register a `clean` task that
    also `doLast { project.delete(project.buildDir) }`
    so `./gradlew clean` (root or local) cleans both
    the build output AND the Vite cache in one pass.
- **`ReactLibPlugin.apply()`** gets the same wiring.
- The two plugins compose correctly: whichever plugin
  is applied first registers `clean`; whichever is
  applied second finds it. Verified by
  `./gradlew :examples:seashell-island:react-ui:clean --dry-run`
  — the output includes BOTH `cleanViteDepsCache` and
  `cleanTsClient` as dependencies of `clean`.

## Test coverage

- `ReactViteDepsCacheSupportTest` — 10 tests pinning
  the static helper's contract:
  - happy-path wipe (clears all seeded files, keeps
    the deps/ directory itself);
  - idempotency (two consecutive wipes = one wipe);
  - plain-file-at-deps-path is not descended;
  - nested subdir inside deps/ is wiped (defensive);
  - sibling `.vite/dev/` (and other Vite subdirs) are
    not touched (forward-compat scope discipline);
  - missing `node_modules/`, `.vite/`, or `deps/` are
    no-ops;
  - null `projectDir` is a no-op;
  - empty deps/ is harmless success;
  - the realistic Session-G shape (`_metadata.json` +
    `chunk-B7VAMJ3U.js` + `react_jsx-runtime.js`) is
    wiped end-to-end.
- `ReactContainerPluginTest` — 4 tests pinning the
  plugin's task-registration + wiring:
  - `cleanViteDepsCacheTaskIsRegistered`;
  - `cleanDependsOnCleanViteDepsCache`;
  - `cleanAlsoDeletesBuildDir` (the BasePlugin-clean
    `doLast { project.delete(buildDir) }` shape that
    the plugin registers when itself the registrar);
  - `cleanViteDepsCacheWipesContentsOnDoLast` (seeds
    a realistic cache, invokes the doLast action list
    directly because `Task.execute()` is not part of
    Gradle's public API; asserts every file gone + deps/
    preserved).
- `ReactLibPluginTest` — 4 tests, parallel to the
  container variant.
- The BasePlugin-compatibility test
  (`cleanReusesBasePluginCleanWhenBaseFirst`) the
  typescript-client coverage has is NOT mirrored here,
  because both `react-container` and `react-lib`
  register their own `assemble` task (deliberately,
  to avoid the `java`-plugin's polyglot invocation).
  Applying `base` before `archipelago.react-container`
  throws "Cannot add task 'assemble' as a task with
  that name already exists" — a structural
  incompatibility. The clean wiring itself would
  compose correctly with `base`; the conflict is at
  the assemble step. Documented in the plugin's
  class-level Javadoc.

## Step 1 — durable vite optimizer bound (noDiscovery + include)

The prior plan's exclude-list was revised mid-session
to a defensive `noDiscovery + include` binding on the
host's vite config, to avoid baking seashell-island's
library choices into the atoll (a violation of the
atoll/island separation principle — the atoll should
not need to know what libraries any specific island
uses; every new island with new chunk-reachable libs
would otherwise force an atoll-side config update).

- **Config shape.** Add `optimizeDeps: { noDiscovery:
  true, include: [...] }` to
  `examples/pacific-atoll/atoll-react-ui/vite.config.ts`.
  Six entries in the include list mirror the host's
  `package.json` runtime deps verbatim: `react`,
  `react-dom`, `react/jsx-runtime`, `react/jsx-dev-runtime`,
  `react-router-dom`, `@module-federation/runtime`.
- **Why this closes the root cause.** Session G
  root cause: the host's Vite optimizer reach-creeps
  into the federation's lazy-load graph; after a
  `pnpm-lock.yaml` rotation, the host's slot-binding
  table (`_jsx37` for the JSX runtime, etc.) becomes
  orphaned and the first federation render crashes.
  With `noDiscovery: true`, the host's optimizer only
  pre-bundles the explicit include list and does not
  crawl transitive or dynamic imports — the federation
  runtime's cross-origin
  `import('http://localhost:5173/remoteEntry.js')` is
  never visited. No reach-creep, no orphan slot
  binding, no `_jsx37 is not a function`.
- **Framework-value-neutrality.** New islands with new
  chunk-reachable libs serve from their own Vite
  origin (`:5173`), not the atoll's, so they need no
  atoll-side config change. The host's chrome still
  benefits from pre-bundling on the constrained list
  (React CJS/ESM interop, MF runtime share-scope
  internals).
- **Trade-off note.** `optimizeDeps: { disabled: true }`
  would also work but pays the full cold-start cost;
  the include-list approach matches what the host
  actually pre-bundle-benefits from — minimal coupling
  to island internals, maximal defense at the
  optimizer seam.
- **Validation (2026-10-19).**
  `./gradlew :examples:pacific-atoll:atoll-react-ui:clean
  assemble` — green. Host `_metadata.json` (curl
  requires dev-server running) contains only the six
  include deps; no MUI / `@emotion/*` /
  `react_jsx-runtime` slot-binding entries. The
  user-side click-through on
  `http://127.0.0.1:5174/seashell` must be re-verified
  end-to-end — once confirmed, this session flips
  Status to "Executed" and Q-22 in
  `atoll-open-questions.md` flips to "closed".

## Status update (this checkpoint)

- Step 0 (Gradle-level clean task) — **executed**
  and tested. `./gradlew :build-plugin:test` green;
  all 18 affected tests pass (10 support + 4 container
  + 4 lib).
- Step 1 (`vite.config.ts` optimizer bound via
  `optimizeDeps.noDiscovery + include`) — **executed
  2026-10-19.** Replaces the original
  `optimizeDeps.exclude` plan mid-session (see the
  "Step 1" section above for the rationale +
  trade-offs). `./gradlew clean assemble` green.
  Pending: in-browser click-through verification on
  `http://127.0.0.1:5174/seashell` (user-side; once
  confirmed, this session flips Status to "Executed"
  and Q-22 flips to "closed").

## Recommended next steps

1. ~~**Step 1 — `optimizeDeps.exclude` ...**~~
   **DONE 2026-10-19 (with revision).** The prior
   lib-specific exclude plan was replaced mid-session
   by a defensive `noDiscovery + include` binding so
   island library choices remain opaque to the atoll
   (see the "Step 1" section above + the JSDoc header
   on the file). `./gradlew
   :examples:pacific-atoll:atoll-react-ui:clean
   assemble` green.
2. **Click-through verification** (the un-blocked
   follow-on): user re-runs `./gradlew clean
   assemble`, starts BFF on `:8090` + both Vite
   SPAs on `:5174` (host) / `:5173` (seashell) in
   background with logs to `/tmp/atoll-debug/`, then
   clicks `/seashell` in the host. Expected: no
   `_jsx37 is not a function`; seashell-island's
   `<HomePage />` mounts inside the atoll's
   `<Outlet />`; the data grid renders. Once
   confirmed, this session flips Status to
   "Executed" and Q-22 in
   `atoll-open-questions.md` flips to "closed".
3. **Session C follow-up vitest pin** (carry-over
   from Session F): a structural assertion that
   `RouteRegistry.tsx` and `application.yml`'s
   `exposedModule:` line don't contain a leading
   `./` for the regression class.
4. **Production SSM path** (carry-over from Session C):
   the production arm replaces the BFF's YAML binder
   with an SSM Parameter Store lookup behind the same
   `GET /api/atoll/remotes` URL. Session G's shape
   change applies equally.
5. **Atoll-shaped `AuthProvider`** (carry-over): a
   separate session in `dev-log/authentication/`.
6. **`@module-federation/runtime` exclusion revisit**
   (carry-over from Session D Step-3's "future
   direction"): revisit whether adding
   `exclude: ['@module-federation/runtime']` to the
   host's vite.config.ts further tightens the chamber.
   Defer to a follow-up unless a real regression
   surfaces.
## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactViteDepsCacheSupport.groovy` | 2026-10-19 19:08 | New. Static helper `wipeViteDepsContents(File projectDir)` for the layer-4 surface. Idempotent; null-safe; missing `node_modules/`, `.vite/`, or `deps/` are no-ops; sibling `.vite/<other>/` subdirs are out of scope. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` | 2026-10-19 19:10 | Modified. Eagerly register `cleanViteDepsCache`. In `afterEvaluate`, find-or-register `clean` (two-case logic matching `TypescriptClientPlugin`); wire the `clean.doLast { project.delete(project.buildDir) }` shape from `BasePlugin.clean`. Comment block captures the session-of-record + cross-references. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy` | 2026-10-19 19:10 | Modified. Same wiring as `ReactContainerPlugin`. Compact one-paragraph block referencing the longer comment on react-container. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/ReactViteDepsCacheSupportTest.groovy` | 2026-10-19 19:12 | New. 10 tests pinning the static helper's contract. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/ReactContainerPluginTest.groovy` | 2026-10-19 19:19 | New. 4 ProjectBuilder tests pinning the plugin's task-registration + wiring. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/ReactLibPluginTest.groovy` | 2026-10-19 19:20 | New. 4 parallel tests for react-lib. |
| `dev-log/atoll/pacific-atoll-session-G-mui-data-grid-jsx-runtime.md` | 2026-10-19 19:30 | New. Session-of-record for the layer-4 surface; chain Session C → D → E → F → G preserved. Step 0 (this checkpoint) executed; Step 1 deferred per the user's instruction. |
| `examples/pacific-atoll/atoll-react-ui/vite.config.ts` | 2026-10-19 19:55 | Added `optimizeDeps: { noDiscovery: true, include: [...6 host deps] }` block; extended header JSDoc with the Session-G rationale. Step 1 closes the layer-4 RUNTIME-001 surface at the source — `noDiscovery` blocks the optimizer's transitive crawl so island lib choices remain opaque to the atoll. |
| `dev-log/atoll/pacific-atoll-session-G-mui-data-grid-jsx-runtime.md` | 2026-10-19 19:55 | Step 1 executed (mid-session revision recorded). The lib-specific exclude plan was replaced by a defensive `noDiscovery + include` binding. Recommended-next-steps reshaped (DONE marker + click-through verification bullet); pre-existing bullet-5 truncation typo fixed. |

