# Session 3a — switch React API generator to `openapi-typescript` + `openapi-fetch` + `openapi-react-query`

## Summary

2026-08-21 14:55 EDT — Pre-Session-3 plan, written in act mode but no
code changes this turn. Captures the decision to swap generators
BEFORE Session 3 (the `core/react/pagination` library) starts, so
Session 3 and Session 4 can land on a stable foundation with native
`useQuery` hooks instead of hand-rolled wrappers.

The plan responds to the Bug 8 backdrop documented in
`dev-log/misc/bug-8-tanstack-hooks-investigation.md` and the
`pagination-end-to-end-plan.md` decision (lines 17-22, 120-126,
489-495) that explicitly contemplates a generator swap. The plan's
"if Hey API keeps introducing blocking bugs" gate is met:

1. v0.66.7's `bin/index.cjs` silently drops `'@tanstack/react-query'`
   from `plugins:` when the user passes `-c <client>` (Bug 8
   finding 3).
2. v0.66.7's TanStack plugin's parameter-pagination pass crashes on
   Springdoc's `exampleSetFlag` field — partially mitigated by the
   spec-stripper, but the plugin is still a behavioural outlier
   (Bug 8 finding 2).
3. v0.99.0's `tanstackReactQuery` is a rename stub; no TanStack code
   is shipped in the release (Bug 8 finding 1). The team has already
   tried and reverted a v0.99.0 bump.

**The chosen replacement is the `openapi-typescript` +
`openapi-fetch` + `openapi-react-query` family** (option B in the
prior-turn discussion). This is the three-package combination that
`@hey-api/openapi-ts` was rebranded *from*; the components are
mature, actively maintained, and emit native `useQuery` hooks without
the upstream bugs.

## Scope (see appendix for the per-file table)

### Files to read before writing

- `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientSupport.groovy` — 1251 lines; the bulk of the generator wiring.
- `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientPlugin.groovy` — 322 lines; task registration.
- `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientConfig.groovy` — 38 lines; resolved-DTO.
- `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientExtension.groovy` — 124 lines; DSL.
- `build-plugin/src/main/groovy/com/archipelago/plugins/react/ApiClientSupport.groovy` — 248 lines; shared BFF-discovery + `.gitignore` helper.
- `build-plugin/src/test/groovy/com/archipelago/plugins/react/OpenApiClientSupportTest.groovy` — 1443 lines; 41 existing tests, several of which assert the v0.66.7-specific output shape.
- `examples/seashell-island/react-ui/openapi-ts.config.ts` — the auto-provisioned config the plugin writes; needs a new shape.
- `examples/seashell-island/react-ui/package.json` — `generate:api` script and `@hey-api/*` devDeps.
- `examples/seashell-island/react-ui/src/api/generated/{types,sdk,client}.gen.ts` — the generated artifacts; will be regenerated.
- `examples/seashell-island/react-ui/src/HelloPanel.tsx` — the existing consumer; will be rewritten to use `openapi-fetch` + `useQuery`.

(Per-file change table follows in the next subsection.)
### Files to write / modify (table — part 1)

| File | Change | Reason |
|------|--------|--------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientSupport.groovy` | Drop `OPENAPI_TS_CLI`, `PLUGIN_TANSTACK`, `PLUGIN_ZOD`, `CLIENT_FETCH` constants. Add `OPENAPI_TYPESCRIPT_CLI`, `OPENAPI_FETCH_RUNTIME`, `OPENAPI_REACT_QUERY_RUNTIME` constants. Update `VALID_TARGETS` to the new three values. Update `configure()` so the resolved devDependencies list reflects the three new packages. Update `provisionOpenApiTsConfig` so the generated `openapi-typescript.config.ts` (renamed) uses the new `{ schemas, services }` config shape. Update `patchPackageJson`'s `generate:api` script to `openapi-typescript` (no `-c` flag needed). Drop the `executeStripNonStandardOpenApiFields` + `stripNonStandardOpenApiFields` + `strippedSpecRelFor` + `NON_STANDARD_OPENAPI_FIELDS` machinery — `openapi-typescript` is a passive types-only generator and does not crash on Springdoc's `exampleSetFlag` (the types-only path never traverses parameters for pagination metadata). Drop `rewriteClientGenBaseUrl` — `openapi-fetch`'s `createClient({ baseUrl })` is the documented API. Drop `rewriteClientGenCreateConfig` — `openapi-typescript` does not emit a client file at all. The stripper and Bug 10/12 rewrites are Hey API-specific escape hatches that go away. | The plugin layer is the single largest change in this session. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientPlugin.groovy` | Drop the `doLast` calls to `executeStripNonStandardOpenApiFields`, `rewriteClientGenBaseUrl`, `rewriteClientGenCreateConfig`. Update the `taskBuilder.configure` block: drop the `strippedSpec_*` output declarations, drop the `client.gen.ts` location assumptions. The `pnpm run generate:api` step now invokes `openapi-typescript` directly; the output is `outputDir/<specName>/{schemas,services}.ts` instead of `client.gen.ts` + `sdk.gen.ts` + `types.gen.ts`. Update the Javadoc on the class. | The plugin entry-point. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientConfig.groovy` | Field rename: `devDependencies` now holds the three-package set, ordered for readability. | Tiny DTO; small update. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientExtension.groovy` | Javadoc only — the DSL block is unchanged. Add a new `'tanstack-query'` value to the target enum to make the "types only" / "types + fetch client" / "types + fetch + react-query" choice explicit. | Documentation update. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/OpenApiClientSupportTest.groovy` | Remove the 9 Bug 8 stripper tests. Remove the 4 Bug 10 v2 `rewriteClientGenBaseUrl` tests. Remove the 3 Bug 12 `rewriteClientGenCreateConfig` tests. Update `configure_defaults_emptySpecsList`'s `devDependencies` assertion. Update `provisionOpenApiTsConfig_*` tests to assert on the new `openapi-typescript.config.ts` shape. Update `patchPackageJson_*` tests for the three new version pins. The 41-test suite becomes a smaller, more focused ~20-test suite. | The test surface shrinks; the remaining tests pin the new shape. |
| `examples/seashell-island/react-ui/openapi-typescript.config.ts` (renamed from `openapi-ts.config.ts`) | New shape: `{ input: '...', output: '...', services: true, schemas: true }`. Plugin auto-provisions when missing; existing `openapi-ts.config.ts` is left in place but no longer read. | The file rename is for clarity only. |
| `examples/seashell-island/react-ui/package.json` | Replace the `@hey-api/*` devDeps with `openapi-typescript` + `openapi-fetch` + `openapi-react-query` runtime deps. Move `@tanstack/react-query` from devDeps to runtime deps. Update `generate:api` script: `"openapi-typescript --config ./openapi-typescript.config.ts"`. | The consumer-side package manifest. |
| `examples/seashell-island/react-ui/src/api/generated/` | Delete `client.gen.ts`, `sdk.gen.ts`, `types.gen.ts`. Regenerate: the new layout is `schemas.gen.ts` (types) + `services.gen.ts` (the Fetch client functions) — one set per spec, landed in `src/api/generated/<specName>/` (the plugin's `outputDir/<name>/` convention). | New generator output. |
| `examples/seashell-island/react-ui/src/HelloPanel.tsx` | Rewrite to use `openapi-fetch`'s `createClient` + `useQuery` from `openapi-react-query` (or to call the `services.gen.ts` functions directly with `useQuery` as the wrapper). The `useState` state machine is removed; `useQuery` provides `data` / `isLoading` / `error` / `refetch` natively. | The reference consumer. |
| `examples/seashell-island/react-ui/src/main.tsx` | Add a `<QueryClientProvider>` wrapper (required by `useQuery`). | Required by the new runtime. |
| `dev-log/pagination/pagination-end-to-end-plan.md` | Update "Decisions" §6 to reflect the new generator. Add a "Generator swap" section explaining the Bug 8 trigger. Mark Session 3 as "pending — generator swap lands first." | The 5-session plan needs a pointing edit. |
| `dev-log/misc/bug-8-tanstack-hooks-investigation.md` | Append a closing entry: "Resolved by Session 3a generator swap. The Hey-API-specific findings stand as a record of the upstream bugs but are no longer blocking." | Closure. |
| `dev-log/openapi-static-gen/react-openapi-client-pickup.md` | Update §"Decision (Q1)" to record the new generator choice. The candidate matrix stays; the highlighted row moves. | The original research doc. |
| `build-plugin/README.md` | No structural change; the "What these plugins standardize" table doesn't name specific generator tooling. | No change. |
| `examples/seashell-island/README.md` | No structural change; the README doesn't name the generator. | No change. |
| `dev-log/pagination/pagination-end-to-end-plan.md` (Session 4 block) | The "Changes" list drops the `useSeashellPage` hand-rolled wrapper: the new `useSeashellPage` is a one-liner around `useQuery` from `openapi-react-query`. | Plan refinement. |

### Files NOT touched

- `examples/seashell-island/spring-service/` — the BFF is generator-agnostic; the OpenAPI spec is the contract.
- `core/spring/pagination/` — JPA-agnostic pagination lib; not affected.
- `core/react/` (Session 3's target directory) — the `<PaginatedTable>` component is generator-agnostic by design. The `fetchPage` contract `(PaginationRequest) => Promise<PaginationResponse<TRow>>` is unchanged. The plugin swap happens before Session 3 starts, so Session 3 lands directly on the new generator.
- `atoll/` — no `atoll` directory in this repo. The original dev-log mentions `atoll-react-ui` and `atoll-react-lib` as the first two consumers, but those are in a different (sister) repo; only `examples/seashell-island/react-ui` is in this repo.

## Markdown reviewed (READMEs scanned per AGENTS.md §1)

- `AGENTS.md` (root) — full (this turn + many prior turns)
- `README.md` (root) — full (this turn)
- `build-plugin/README.md` — full (this turn)
- `examples/seashell-island/README.md` — full (this turn)
- `dev-log/` — no `README.md` (per prior sessions' scans)
- `examples/seashell-island/react-ui/` — no `README.md`
- `examples/seashell-island/spring-service/` — no `README.md`
- `examples/seashell-island/` (parent of `react-ui/`, `spring-service/`) — `README.md` (full)
- `core/` (parent of the new `core/react/pagination/`) — no `README.md` (per `ls -la core/` in prior sessions)
- `core/spring/pagination/README.md` — full (read in pagination-table-skeleton.md session)
- `core/spring/jpa/README.md` — pagination section (read in pagination-table-skeleton.md session)
- `core/spring/` (parent of `pagination/`, `jpa/`) — no `README.md` (per `ls -la core/spring/` in prior sessions)
- `/` (root) — `README.md` (full) and `AGENTS.md` (full)

## Constraints extracted

- **`core/spring/pagination` is JPA-agnostic.** Mapper returns Spring Data `Pageable` / consumes `List + totalCount`. Never imports `jakarta.persistence` or `org.springframework.data.domain.Page`. The pagination plan's design is unchanged.
- **`core/react/pagination`'s `fetchPage` contract is generator-agnostic.** The Session 3 library is built to consume `(PaginationRequest) => Promise<PaginationResponse<TRow>>`. This is the property that makes the generator swap safe to insert between Session 1/2 and Session 3/4.
- **`archipelago.react-lib` / `archipelago.react-container` plugin shape** is unchanged. The `archipelago.react-openapi-client` plugin is still opt-in; the DSL block `openapiClient { target = ... specs { spec(...) { ... } } }` is unchanged on the consumer side.
- **The plugin's auto-provisioner is idempotent** (per the existing tests). The new `openapi-typescript.config.ts` file replaces `openapi-ts.config.ts` cleanly: the provisioner writes the new file when missing and leaves it alone on subsequent runs.
- **The BFF's `archipelago.spring-service-openapi` plugin is generator-agnostic.** The static spec task writes `build/openapi/openapi.{json,yaml}` unchanged. The stripper is the only generator-specific BFF-side artefact, and it lives in the *consumer's* build (it writes to `build/openapi-stripped/`), so removing it doesn't touch the BFF.
- **The Bug 8 partial fix (the spec-stripper) becomes obsolete** under `openapi-typescript`: the types-only generator does not crash on `exampleSetFlag` because it does not run the parameter-pagination pass that the Hey API plugin's TanStack plugin runs. The 4 Bug 10 v2 and Bug 12 rewrites also become obsolete: `openapi-fetch`'s `createClient({ baseUrl })` is the documented API, and the types-only generator does not emit a `client.gen.ts` at all.

## Decisions

1. **Pick the three-package family, not Orval or Kubb.** `openapi-typescript` + `openapi-fetch` + `openapi-react-query` is the smallest possible change from the current state — same types philosophy, same Fetch client, same React Query hooks. Orval and Kubb would force a wholesale rewrite of the plugin's task graph and the per-spec `outputDir/<name>/` layout. The plan defers Orval/Kubb to a future evaluation if the three-package family itself disappoints.
2. **Drop the spec-stripper entirely.** The stripper exists to work around the Hey API TanStack plugin's crash. The new generator has no TanStack plugin and no equivalent crash; keeping the stripper is dead code. (The stripper could in principle be kept as a defensive measure, but defensive code without a triggering upstream bug is an active liability — it has to be maintained forever, and the Bug 8 test for the stripper already has a non-trivial `assertEquals(3, removed)` count that is specific to the Hey API plugin's behaviour.)
3. **Move `@tanstack/react-query` to runtime deps.** Under the new generator, `useQuery` is a runtime dep, not a hand-rolled-wrapper dep. This is the smallest possible change to `package.json` and matches the npm convention.
4. **Keep `<PaginatedTable>`'s `fetchPage` contract unchanged.** The plan's "the library is generator-agnostic" property is the load-bearing constraint; everything else can move.
5. **Keep `examples/seashell-island/react-ui/src/HelloPanel.tsx`'s verification role** but rewrite the implementation. The end-to-end smoke (docker compose + bootRun + pnpm dev) still depends on the panel rendering; the implementation now uses `useQuery` instead of `useState`. The new shape is *smaller* than the current `useState` state machine.
6. **No migration of `atoll-*` consumers in this session.** Those are in a different repo and the plugin's auto-provisioner will pick up the new generator on next build. The `openapi-ts.config.ts` → `openapi-typescript.config.ts` rename is the only consumer-facing change that requires manual action, and the new provisioner will write the new file when the old one is gone.

## Verification

- `./gradlew :build-plugin:test` — 41 → ~20 tests; all green. The dropped tests' coverage moves to the new generator's end-to-end smoke.
- `./gradlew :examples:seashell-island:spring-service:test` — unchanged; 5 tests, 0 failures.
- A clean-clone end-to-end smoke: `docker compose up -d`, `./gradlew :examples:seashell-island:spring-service:bootRun`, `pnpm run dev` in `pagination/react-ui`, observe the grid render and `useQuery` lifecycle on the network tab. **The grid rendering is Session 4 work; Session 3a verifies only that `useQuery` works for the `hello()` call in `HelloPanel`.**
- `pnpm run generate:api` (the new shape: `openapi-typescript --config ./openapi-typescript.config.ts`) runs without crash on the BFF's stripped spec; emits `schemas.gen.ts` and `services.gen.ts` into `src/api/generated/default/`.
- `pnpm run build` passes `tsc --noEmit` on the rewritten `HelloPanel.tsx`.

## Out of scope

- Session 3 (the `core/react/pagination` library) — a separate session. Session 3a only swaps the generator and rewrites `HelloPanel.tsx`.
- Session 4 (the `useSeashellPage` consumer) — a separate session. Session 3a's deliverable is a working `useQuery` shape for `HelloPanel`; `useSeashellPage` will follow the same pattern in Session 4.
- Migration of any other `archipelago.react-openapi-client` consumer — there is exactly one (`examples/seashell-island/react-ui`) in this repo.
- Removal of the Bug 8 dev-log file — keep it as a historical record of the upstream bugs; the closing entry is the resolution pointer.

## Recommended next steps (post-Session-3a)

- **Session 3 — `core/react/pagination` library** (the original plan's Session 3). The plan's design is unchanged; the library lands on a clean generator.
- **Session 4 — `examples/seashell-island/react-ui` consumer** (the original plan's Session 4). The `useSeashellPage` hook becomes a one-liner around `useQuery` from `openapi-react-query`. The plan's verification gate (docker compose + bootRun + pnpm dev) is unchanged.
- **Session 5 — verify, document, dev-log** (the original plan's Session 5). The plan's dev-log updates are unchanged; add a closing pointer to this Session 3a file.
- **Post-Session-5 — file the upstream Bug 8 report** (the plan's deferred Bug 8 action). The findings 1/2/3 in `dev-log/misc/bug-8-tanstack-hooks-investigation.md` are still real upstream bugs in `@hey-api/openapi-ts`; this repo no longer uses that toolchain, but other projects will.

## Review (2026-08-21 15:25 EDT, plan-mode critique)

A line-by-line critique of the plan above, run before any code
changes. Sources consulted this turn: the live plugin source
(`build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClient{Support,Plugin,Config,Extension}.groovy`,
`ApiClientSupport.groovy`), the test file
(`OpenApiClientSupportTest.groovy`, 41 `@Test`s counted), the
three consumer `package.json`s (`examples/seashell-island/react-ui/`,
`atoll/atoll-react-ui/`, `atoll/atoll-react-lib/`), the existing
`HelloPanel.tsx` / `openapi-ts.config.ts`, the npm pages for
`openapi-typescript@7.13.0`, `openapi-fetch@0.17.0`,
`openapi-react-query@0.5.4`, and the prior dev-log entries
(`bug-8-tanstack-hooks-investigation.md`,
`pagination-end-to-end-plan.md`,
`react-openapi-client-pickup.md` lines 1-686, the Q1/Q2/Q3
decisions in particular).

### What I agree with

1. **The triggering bugs are real and well-documented.** The
   Bug 8 findings (1/2/3) are end-to-end-verified, and the
   documented "if Hey API keeps introducing blocking bugs" gate
   in `pagination-end-to-end-plan.md` (lines 17-22) is met.
2. **The destination family is the right pick.** All three
   packages live on the `openapi-ts/openapi-typescript` monorepo,
   are `openapi-ts.dev`-hosted, and the `useQuery("get", path,
   opts)` shape maps 1:1 to the existing BFF contract.
3. **Dropping the `createConfig` rewrite is a genuine win.**
   It's a v0.1.x-runtime compatibility shim; `openapi-fetch` is
   a clean factory API.
4. **Dropping the stripper is a defensible call** —
   `openapi-typescript` is a types-only generator and the Bug 8
   `mediaTypeObject` crash is in Hey API's parameter-pagination
   IR, which the new family never runs.

### Disagreements / gaps

#### 1. "Exactly one consumer" is wrong about the repo, not just the plugin

The plan says: *"There is exactly one
(`examples/seashell-island/react-ui`) consumer in this repo"* and
*"the plugin's auto-provisioner will pick up the new generator
on next build."* Repo reality (this turn):

- `examples/seashell-island/react-ui/build.gradle` — **applies** `id
  "archipelago.react-openapi-client"`. Plugin consumer.
- `atoll/atoll-react-ui/package.json` — `"@hey-api/openapi-ts":
  "^0.66.0"` + `"generate:api": "openapi-ts -i
  ../atoll-spring-service/build/openapi/openapi.json --config
  ./openapi-ts.config.ts"`. **No plugin applied.** Hand-rolled.
- `atoll/atoll-react-lib/package.json` — same: hardcoded
  `@hey-api/openapi-ts ^0.66.0`, no plugin.
- No `openapi-ts.config.ts` exists in either atoll module
  (`find` returned only the pagination one). Their `generate:api`
  scripts reference `--config ./openapi-ts.config.ts` against a
  file that does not exist on disk — so the atoll build is
  already broken for that line, just latent.

**Implication:** the plan's auto-provisioner claim is *literally*
true (the atoll modules don't apply the plugin), but the "the
new generator will pick up on next build" sentence is
misleading. After Session 3a, the atoll consumers will **keep
using `@hey-api/openapi-ts` and stay broken**. The plan should
either (a) delete the atoll hardcoded scripts + add a "migrate
atoll in Session 3b" item, or (b) leave them alone but call out
that atoll has an outstanding, pre-existing breakage unrelated
to the Session 3a work.

#### 2. The CLI input shape is fundamentally different and the plan glosses over it

`@hey-api/openapi-ts` accepts an `inputs: { name: 'path' }` map
(v0.99+) or `input: 'string'` (v0.66), and emits one client per
entry into a subdir named after the key. That is the entire
reason the plugin's `OpenApiClientConfig.specs` list exists and
the `cfg.specs.eachWithIndex { entry, idx -> subOutput = new
File(rootOutput, entry.name) }` block produces one output
subdir per spec.

`openapi-typescript` v7.13.0 (confirmed on npm this turn) takes
**a single file path**:

```
npx openapi-typescript ./path/to/my/schema.yaml \
  -o ./path/to/my/schema.d.ts
```

It emits a single `.d.ts` file. There is no multi-input map, no
per-spec subdir, and no `{ schemas, services }` output naming.
The plan's "the output is
`outputDir/<specName>/{schemas,services}.ts` instead of
`client.gen.ts` + `sdk.gen.ts` + `types.gen.ts`" is **factually
wrong** — those filenames are Hey API's `pluginListFor` output
(see `OpenApiClientSupport.groovy:1178-1180`), not
`openapi-typescript`'s.

**Concrete consequences:**

- For N>1 specs, the plugin needs to call `openapi-typescript`
  **N times** (once per spec), each with a different `-i` and
  `-o`. The "one config file, one pnpm run, one client per
  entry" mental model the v0.66.7 setup was getting away with
  does not exist here.
- The "renamed `openapi-typescript.config.ts`" is misleading:
  v7's CLI does not support a config file the way Hey API does.
  The recommended shape is purely flag-driven. The plan should
  either (a) drop the config-file provisioner entirely and put
  all flags in the `generate:api` npm script, or (b) keep the
  file as a hand-editable reference but have the script ignore
  it. (a) is simpler and matches the upstream CLI shape.
- The "output per spec" path should be:
  `src/api/generated/<specName>.d.ts` (one `.d.ts` per spec),
  and the consumer imports `paths` from each.

#### 3. The `VALID_TARGETS` enum is gone — and so is its "target" concept

The plan says: *"Update `VALID_TARGETS` to the new three
values."* But `openapi-typescript` has no concept of "plugins"
or "target variants" — it is a single CLI that emits one file.
The "fetch / fetch+tanstack-query / fetch+zod" toggle is a Hey
API `pluginListFor` abstraction
(`OpenApiClientSupport.groovy:1178-1180`) layered on top of
Hey API's plugin system. The new family does not need that
toggle:

- `openapi-typescript` always emits types.
- `openapi-fetch` is a runtime library; you either depend on it
  or you don't. There's no "emit mode" — you write your own
  client wrapper (or use the snippet from the README).
- `openapi-react-query` is the same — a runtime that wraps the
  fetch client.

**Concrete consequence:** the `target` DSL field should be
**dropped from `OpenApiClientExtension`**, or replaced by a
`openapiClient { fetch: true, reactQuery: true }` boolean pair.
The `OpenApiClientConfig.target` field goes away. The
`pluginListFor` method goes away. `configure()` becomes
simpler. This is what `react-openapi-client-pickup.md` Q2
(lines 70-76) hints at but never committed to: the "Q2
TanStack Query plugin" decision was always going to be a
"target toggle" hack because Hey API needed it; with the new
family the answer is "add `@tanstack/react-query` to your
`package.json` if you want hooks".

#### 4. `useQuery` requires a `QueryClient` provider — the plan omits this

`openapi-react-query`'s `createClient(fetchClient)` returns a
`$api` object whose `useQuery` is a thin wrapper around
`@tanstack/react-query`'s `useQuery`. That wrapper **requires
a `<QueryClientProvider>` in the React tree** or every call
throws "No QueryClient set". The atoll shell has
`@tanstack/react-query` in `dependencies` (not just devDeps —
see `atoll/atoll-react-ui/package.json:22`), and the
`core-react-lib` dependency tree pulls in the provider. But
the pagination example's `src/main.tsx` (read in full this
turn) is **just**
`createRoot(...).render(<StrictMode><HelloPanel /></StrictMode>)`
— no provider.

The plan's "HelloPanel verification: `useQuery` works for
the `hello()` call" implicitly assumes a
`QueryClientProvider` somewhere. The plan should add an
explicit, minimal mount in `src/main.tsx` (one `QueryClient`,
one `QueryClientProvider` wrapping `<HelloPanel />`).
Without it, the Session 3a verification will fail at
runtime, not at typecheck, and the failure will be
mysterious.

This is a one-time choice per app; the
`core/react/pagination` library (Session 3) should be
**provider-agnostic** — the *consumer* mounts the provider
once at the app root, the library just calls `useQuery`. The
plan should pin that contract.

#### 5. The "41 → ~20 tests" claim is plausible but undercounted

I counted 41 `@Test` annotations in
`OpenApiClientSupportTest.groovy` (confirmed via
`grep -c "^    @Test"`). The plan says they drop to ~20.
Back-of-envelope:

- **Drop completely (Hey-API-specific):** the 9 stripper
  tests (`stripNonStandardOpenApiFields_*`,
  `executeStripNonStandardOpenApiFields_*`,
  `strippedSpecRelFor_*`, `nonStandardOpenApiFields_*`); the
  4 `rewriteClientGenBaseUrl_*` tests; the 4
  `rewriteClientGenCreateConfig_*` tests. That's **17 tests
  gone outright**, not 21.
- **Modify (rewrite for new family):** the 7 `configure_*`
  tests (lines 68-274) — `devDependencies` and the `target`
  field change, but the `specs`/`outputDir`/`bffBaseUrl`
  shape is unchanged. ~7 tests stay, with new assertions. The
  7 `patchPackageJson_*` tests — keep most, change the devDep
  list. The `configure_multiSpec` test needs a new shape
  because the CLI takes one file at a time.
- **Drop (config-file provisioner goes away):** the 6
  `provisionOpenApiTsConfig_*` tests (lines 276-601) — see
  finding 2.

Realistic number: **~25-30 tests, not ~20**. The plan's
"all green" verification gate is fine; just the count is
off by ~5-10. Worth getting right so the next session can
verify against a real target.

#### 6. The "generator-agnostic" claim in principle 4 needs one caveat

The plan says: *"the plugin's contract to consumers is
`src/api/generated/<specName>/` — the contents change, the
directory shape doesn't."* True, with one wrinkle: the
`paths` export from `openapi-typescript` v7 is a single
**type-only** file (`.d.ts`) with no `client.gen.ts`
companion. Consumers today
`import { hello, HelloResponse } from './api/generated'`
(see `HelloPanel.tsx:38`). After Session 3a the import
becomes
`import type { paths } from './api/generated/default.d.ts';
import createClient from 'openapi-fetch'; ...`. The
"directory shape doesn't change" claim is true; the
**import shape** changes meaningfully and the plan should
call this out so the consumer rewrite (`HelloPanel.tsx`)
and the docstring updates land in lockstep.

#### 7. The `openapi-fetch` and `openapi-react-query` need a wrapper module — pin the wiring snippet

The recommended pattern is a small per-consumer
`src/api/client.ts` that the provisioner auto-writes:

```ts
import createFetchClient from 'openapi-fetch';
import { createClient } from 'openapi-react-query';
import type { paths } from './generated/default'; // <specName>.d.ts
export const fetchClient = createFetchClient<paths>({
  baseUrl: import.meta.env.VITE_BFF_BASE_URL
    ?? 'http://localhost:8080',
});
export const $api = createClient(fetchClient);
```

This is the canonical snippet from both READMEs.
Auto-provisioning it via the plugin (idempotently, like the
current `client.gen.ts` rewrites) means the consumer only
writes `<HelloPanel />` and never has to re-derive the
wrapper. The plan should add this to the per-file change
table — it directly substitutes for the `client.gen.ts`
Hey API used to emit.

#### 8. `openapi-typescript` types are type-only — there's no SDK to call

`openapi-typescript` emits a `.d.ts` file that gives you
`import type { paths } from "./schema"`. It does **not**
emit a `hello()` function. `openapi-fetch`'s
`client.GET("/hello")` uses string-literal paths and infers
everything from the `paths` type. `openapi-react-query`
builds on top of that with `$api.useQuery("get", "/hello",
...)`.

**The consumer code shape changes substantially**, not just
the import path. Today's `HelloPanel.tsx:38` does:

```ts
import { type HelloResponse, hello } from './api/generated';
hello().then((result) => { result.data, result.error });
```

Tomorrow's equivalent is:

```ts
import type { paths } from './api/generated/default';
import { $api } from './api/client';
const { data, error, isPending } =
  $api.useQuery('get', '/api/hello');
```

This is a **bigger consumer rewrite** than the plan
acknowledges. The plan's "new shape is *smaller* than the
current `useState` state machine" is true (no more manual
`useState` for `data`/`error`/`status`), but it is not a
5-line diff — it's a full re-wire of the imports and the
data-access pattern. Worth sizing correctly.

`HelloResponse` either gets a local
`type HelloResponse =
  paths['/api/hello']['get']['responses'][200]['content']['application/json']`
line, or a per-consumer helper type generated by the
plugin. Lean toward the local type for Session 3a (matches
the example's existing local-helper style) and add a
"should the plugin emit named response types?" question to
"Open questions" rather than over-scope Session 3a.

#### 9. The `bffBaseUrl` story simplifies, but the Q3 decision still needs a per-env story

`openapi-fetch`'s `createClient({ baseUrl })` is the
documented runtime API — no post-generation rewrite
needed. The plan correctly drops `rewriteClientGenBaseUrl`.
But the **Q3 decision** (Vite
`import.meta.env.VITE_BFF_BASE_URL`) is wired in by the
consumer's hand-written `src/api/client.ts`, not by the
plugin. The plugin just provisions a placeholder; the
developer fills in the env-var lookup. The plan should
specify this clearly so the Session 3a `HelloPanel` rewrite
doesn't end up hardcoding `http://localhost:8080` in the
wrapper.

#### 10. The "what about the atoll hardcoded scripts" question needs Session 3b or an explicit deferral

The atoll modules' `package.json` files (full read this
turn) are pre-existing broken: they reference `--config
./openapi-ts.config.ts` against a file that does not exist
on disk, and they import nothing from a generated client.
This is **not** Session 3a's problem to fix, but the plan
should:

- Acknowledge it in "Out of scope" (the plan's current
  wording is right about the *plugin*, but doesn't
  acknowledge the atoll hand-rolled scripts).
- Either add a Session 3b ("Migrate atoll-react-ui and
  atoll-react-lib to the new family") to the
  recommended-next-steps list, or file it under
  "Post-Session-5" so it doesn't get lost.

If the atoll migration lands, it'll need exactly the same
plugin work as the pagination example (apply the plugin,
delete the hardcoded `generate:api` line, run the new
provisioner, fix imports). So all the Session 3a code
should be written with **"will the atoll shell also use
this?"** as a design constraint.

#### 11. The `Bug 8` reference at the top of the plan is good but the closing pointer is missing

The plan opens with the three Bug 8 findings as the
trigger. The "Recommended next steps" section says
*"Post-Session-5 — file the upstream Bug 8 report"*. That
closing action item is fine, but the plan should also
explicitly say: **"the closing entry in
`dev-log/misc/bug-8-tanstack-hooks-investigation.md` will be a
Session-3a pointer"**. Without it, the next reader of Bug
8 has to grep for "swap" or "openapi-typescript" to find
the resolution. The pickup dev-log already has the Bug 8
entry pattern; this is a 1-line addition that pays off the
next time someone reads Bug 8.

#### 12. The plan's "Out of scope" list omits one thing: `documentation/architecture/archipelago-frontend-architecture.md`

The architecture doc was cited in the pickup file (line
113) as the source of the "each island's `api/generated/`
is not exported" rule. If that doc references
`@hey-api/openapi-ts` by name (I didn't read the doc this
turn — recommend reading it before implementation), the doc
needs a one-line update to point at the new family. If it
doesn't reference the tool by name, no action needed.
Worth a grep.

#### 13. The plan needs an explicit verification of *runtime*, not just typecheck

`./gradlew :build-plugin:test` (41 → 30-ish) and `pnpm run
build` (tsc --noEmit) are good for type-level guarantees.
But the Session 3a deliverable is *"a working `useQuery`
shape for `HelloPanel`"* — and `useQuery` is a runtime
hook. The plan's "verify only that `useQuery` works for
the `hello()` call in `HelloPanel`" needs a concrete path:

- `docker compose up -d` in `examples/seashell-island/`
- `./gradlew :examples:seashell-island:spring-service:bootRun`
  (the BFF)
- `pnpm run dev` in `examples/seashell-island/react-ui` (Vite
  dev server on :5173, BFF on :8080)
- Open `http://localhost:5173/`, click "Call /api/hello",
  confirm in DevTools that:
  - One `GET /api/hello` request fires on click.
  - The `isPending` → `data` transition renders the
    response.
  - No `QueryClient` warning in the console.
  - Network tab shows the request goes through the Vite
    `/api` proxy to the BFF (per `main.tsx`'s existing
    comment).
- The grid rendering is **explicitly Session 4** (the plan
  correctly excludes it) — Session 3a's bar is "`useQuery`
  works for the `hello()` call".

This is implicit in the plan but should be made a 3-bullet
checklist under "Verification". Right now "the grid
rendering is Session 4 work; Session 3a verifies only that
`useQuery` works" is a single sentence and easy to misread.

#### 14. The plan is missing a "what if `openapi-react-query` v0.5.4 also has a blocker" risk

The plan's three-pick comes from the August 2026 npm
research. `openapi-react-query@0.5.4` is the latest, but
it's pre-1.0 (6-month-old publish per the npm page this
turn). `openapi-fetch@0.17.0` is also pre-1.0 but has 4.9M
weekly downloads and 1k+ dependents — battle-tested.
`openapi-typescript@7.13.0` has 4.2M weekly downloads —
battle-tested. The 1kB `openapi-react-query` is the one with
the thinnest adoption surface (282k weekly downloads, 36
dependents).

The plan should add: *"if `openapi-react-query` ships a
v0.5.5+ that breaks the `useQuery("get", path)` pattern,
fall back to calling `fetchClient.GET(path, opts)` directly
inside a hand-rolled `useQuery` from `@tanstack/react-query`.
The plugin's `openapiClient { reactQuery: false }` boolean
(per finding 3) becomes the escape hatch."* The cost of
writing that one extra sentence is low; the cost of
discovering it during Session 4 is high.

#### 15. The plan should pick an answer to "where does the stripped spec path go"

The plan drops the stripper (correct —
`openapi-typescript` doesn't trip on `exampleSetFlag`). But
the `provisionOpenApiTsConfig` currently writes
`input: 'build/openapi-stripped/<specName>.json'` (per the
test at line 337, "Bug 8 post-fix shape"). With the
stripper gone, the input reverts to the **raw BFF path**
(the pre-Bug-8 shape, line 645 of the pickup:
`'../spring-service/build/openapi/openapi.json'`). The plan
should make this explicit: *"the generated `package.json`'s
`generate:api` script will pass the raw BFF sibling-relative
path (the pre-Bug-8 shape) directly, not the stripped
descendant path; the `build/openapi-stripped/` tree is no
longer produced"*. Otherwise the next reader of the plugin
will wonder why the stripped-spec path is in the test but
not in the new script.

#### 16. The `openapi-typescript` v7 `--enum`, `--default-non-nullable` flags are real and worth pinning

`openapi-typescript` v7's CLI accepts flags that change the
generated types' strictness: `--enum` (emit string-literal
unions instead of `enum` keyword), `--default-non-nullable`
(treat `default: null` as `null`, not optional),
`--additional-properties` (control `additionalProperties:
true` behaviour), `--empty-objects` (control `{}` shape).
The plan should pin a default set in the provisioner (or
in the `generate:api` script) so the type strictness is
consistent across consumers. My recommendation:
`--enum --default-non-nullable` — these match the
`tsc --strict` and `noUncheckedIndexedAccess: true`
settings the upstream docs recommend alongside the package
(per the npm page this turn), and they produce types that
are *stricter* than what Hey API's `useQuery` example uses,
which means typecheck will catch more drift at the
boundary. Flag defaults can be exposed via
`openapiClient { flags = [...] }` later if needed; for
Session 3a, hardcode the two above.

#### 17. The plan's "out of scope: atoll consumers" is right but the atoll modules' `src/main.tsx` needs a sanity check

`atoll-react-ui/src/main.tsx` (read this turn) imports
`ShellFrame` only. There's no `QueryClientProvider`. The
atoll shell **does** have `@tanstack/react-query` in its
`package.json` `dependencies` (line 22, full read this
turn), but no provider code was visible in `src/`. If atoll
already provides a `QueryClient` somewhere (e.g., in a
future `<App>` wrapper, or in a `module-entry.ts`), the
Session 3a work doesn't need to touch it. If it doesn't,
**the atoll shell is also missing the provider** and the
eventual atoll migration will hit the same issue.
Recommend: before Session 3a, `grep -rn "QueryClient"
atoll/` to confirm one way or the other. The plan can defer
this to "Post-Session-5 — verify atoll has a QueryClient
provider before migrating" but should not silently assume.

#### 18. The plan's tone: pre-Session-3 vs. "the foundation is going to shift"

The plan opens with *"BEFORE Session 3 starts, so Session 3
and Session 4 can land on a stable foundation."* That's the
right framing — Session 3 (`core/react/pagination`) and
Session 4 (`useSeashellPage` consumer) both depend on a
working `useQuery` shape. But the plan also says *"the
library lands on a clean generator"*, which is true in
spirit and misleading in letter: the **library**
(`core/react/pagination`) is generator-agnostic by design
(per the plan's own principle 4: "Keep `<PaginatedTable>`'s
`fetchPage` contract unchanged"). What Session 3 actually
lands on is "a working `openapi-react-query` reference
implementation that Session 3's library can import and wrap".
The plan should make that distinction explicit, because if
Session 3's author misreads the "clean foundation" framing,
they'll reach into the plugin's internals when they should
be reaching for `openapi-react-query`'s public API.

### Summary of changes I'd want before implementation

In rough priority order:

1. **Drop the config-file provisioner** or change the plan to
   "keep the file as a hand-editable reference; the script is
   flag-driven". The v7 CLI doesn't read it.
2. **Replace the `<specName>/{schemas,services}.ts` output
   claim** with the real shape: `src/api/generated/<specName>.d.ts`,
   one file per spec, one CLI invocation per spec.
3. **Drop the `target` DSL field** (or convert it to a
   `fetch: true` / `reactQuery: true` boolean pair) — the
   "plugin selector" concept doesn't exist in the new family.
4. **Add a `QueryClientProvider` to `src/main.tsx`** of the
   pagination example, with a one-line comment that consumers
   mount their own provider at the app root.
5. **Add the `src/api/client.ts` auto-provisioner** to the
   plugin's per-file change table (the `$api` + `fetchClient`
   wrapper).
6. **Add a Session 3b "migrate atoll-react-ui and
   atoll-react-lib"** to the recommended next steps, or an
   explicit "atoll has pre-existing, unrelated breakage that
   the Session 3a plan does not touch".
7. **Revise the test count from ~20 to ~25-30** and call out
   which tests drop outright (17 stripper/rewrite tests),
   which keep with new assertions (~7 `configure_*` + ~7
   `patchPackageJson_*`), and which need a new shape (~3
   multi-spec + provisioner tests).
8. **Pin `--enum --default-non-nullable` flags** in the new
   `generate:api` script (or expose via the DSL).
9. **Add a runtime smoke verification checklist** (3 bullets)
   to the Verification section, not just the "useQuery works"
   sentence.
10. **Add a Bug 8 closing-pointer commitment** to the plan's
    "Recommended next steps" — explicit one-liner.
11. **Add a "what if `openapi-react-query@0.5.x` breaks" risk
    sentence** (per finding 14).
12. **Re-read `atoll/README.md` and
    `documentation/architecture/archipelago-frontend-architecture.md`**
    before implementation to close the README-gate gap and
    confirm no atoll-specific guidance is being missed.

### Verdict

The plan's **direction is right and the timing is right** —
Bug 8 is the documented gate, the new family is mature and
well-suited to the contract, and dropping the stripper + two
rewrites is a real cleanup. The plan is **not ready to
implement as written** because (1) the CLI-input shape is
mis-stated and forces a redesign of the multi-spec case, (2)
the `target` enum doesn't carry over and the plan doesn't
notice, (3) the `useQuery` provider story is missing, and
(4) the "exactly one consumer" framing is too narrow. With
the 12 changes above addressed, the plan becomes a
one-session, ~3-file, ~30-test implementation with a clear
verification path and a clean handoff to Session 3.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/pagination/pagination-generator-swap-plan.md` | 2026-08-21 14:55 | New file. Pre-Session-3 plan: swap `@hey-api/openapi-ts` for `openapi-typescript` + `openapi-fetch` + `openapi-react-query`. No code changes this turn; this is the plan-only record. |
| `dev-log/pagination/pagination-generator-swap-plan.md` | 2026-08-21 15:25 | Plan-mode critique appended. The agent reviewed the plan against the live plugin code, the existing tests, the atoll consumers' `package.json`s, the npm pages for the three new packages, and the prior dev-log entries. 18 findings captured in a new "Review" section; the verdict is that the plan's direction is right but it is not ready to implement as written. No code changes this turn; this is the review-only record. |

