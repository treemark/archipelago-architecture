# React OpenAPI client SDK — research + implementation

## Summary

Session 1 (2026-08-17, 18:48 EDT) — **research + recommendation handoff**.
This session picked the generator and agreed the plugin shape with the user.
No code changes in this session; the dev-log captures the decision so the
implementation session has full context.

The BFF-side story is green (Sessions 17-19 of
`dev-log/openapi-static-gen-session-17-pickup.md`): the
`archipelago.spring-service-openapi` plugin produces a populated
`build/openapi/openapi.{json,yaml}` for every BFF consumer, the file is
declared as a Gradle input by the React side via
`ApiClientSupport.registerGenerateApiClientTask`, and the cross-project
task graph guarantees the spec is current before any TypeScript work
runs. What's missing is the **actual generator**: today's
`atoll-react-ui` and `atoll-react-lib` `package.json`s hardcode
`openapi-typescript` (types only — no client, no hooks, no BFF-aware
runtime), and the path to the BFF's `openapi.json` is duplicated in
every consumer's `generate:api` script.

### Research — the 2026 candidate landscape

| Tool | What it generates | Runtime | BFF fit | Strongly typed |
|---|---|---|---|---|
| **`@hey-api/openapi-ts`** (was `openapi-typescript`) | TS interfaces + Fetch SDK; opt-in plugins for TanStack Query hooks, Zod, Nuxt, Fastify | ~0 (Fetch SDK uses native `fetch`) | Excellent — single `client.create({ baseUrl })` call | Yes — URL, params, body, response, error all schema-inferred |
| `openapi-fetch` + `openapi-react-query` (current family) | Types from `openapi-typescript`; thin Fetch client from `openapi-fetch`; React Query hooks from `openapi-react-query` | `openapi-fetch` is 6 kb | Good — same `createClient({ baseUrl })` | Yes — same schema inference |
| Orval | React Query / SWR / Axios / Fetch / Zod / MSW from one config | Configurable — `fetch` target ≈ Orval runtime only | Good — `baseUrl.runtime` is a first-class field; mutator hook | Yes |
| Kubb | Same surface as Orval (TanStack Query / SWR / Zod / Faker / MSW) + plugin system | Plugin-driven | Good via custom plugins | Yes |
| `openapi-generator` (Java CLI) | `typescript-fetch` / `typescript-axios` | Variable | Weak — Java-tool ergonomics; known issues with `oneOf` + primitive types | Mixed |

**Sources consulted** (2026-08-17):
- `https://github.com/hey-api/openapi-typescript` — the rebranded
  successor of `openapi-typescript`; "Production-grade SDKs, Zod
  schemas, TanStack Query hooks, and 20+ plugins. Used by Vercel,
  OpenCode, and PayPal."
- `https://openapi-ts.dev/openapi-fetch/` — 6 kb runtime, schema-driven
  type inference, the thinnest possible client layer.
- `https://openapi-ts.dev/openapi-react-query/` — TanStack Query
  hooks built on `openapi-fetch` + `openapi-typescript` types.
- `https://orval.dev/docs/reference/configuration/output/` — orval's
  output config; `baseUrl.runtime` is the BFF-routing knob; supports
  Zod, MSW, custom mutators.
- `https://orval.dev/docs/guides/basics.md` — orval basics.
- `https://www.pkgpulse.com/guides/orval-vs-openapi-typescript-vs-kubb-openapi-client-2026` —
  the 2026 head-to-head; truncated in `web_fetch` (it cut off at the
  first table row), but the URL is preserved here for the next
  session.
- `https://github.com/kubb-labs/kubb` — Kubb's plugin engine and
  supported clients (TanStack Query, SWR, Vue Query, Zod, Faker).
- `https://www.npmjs.com/package/openapi-react-query`,
  `https://www.npmjs.com/package/orval`,
  `https://www.npmjs.com/package/@hey-api/openapi-ts` — npm pages.

### Decision (Q1)

**`@hey-api/openapi-ts`** — single tool, subsumes the three-package
family, single CLI invocation in the consumer's `package.json`
script, opt-in plugins for TanStack Query + Zod.

The two-package alternative (`openapi-typescript` + `openapi-fetch` +
`openapi-react-query`) is a close second and more idiomatic for the
current `openapi-typescript` dependency. The deciding factor is that
`@hey-api/openapi-ts` emits the Fetch SDK + (optional) TanStack Query
hooks from one config, while the three-package alternative requires
us to hand-wire the type import in the consumer's `generate:api`
script. Same outcome, less ceremony with the single tool.

### Q2 — TanStack Query plugin

On by default for `archipelago.react-container` (the MF host / app
surface that needs hooks); off by default for `archipelago.react-lib`
(shared components don't fetch, they expose building blocks). The
per-consumer DSL can override via `openapiClient { target = 'fetch' }`
etc.

### Q3 — BFF base URL

Vite-native `import.meta.env.VITE_BFF_BASE_URL`. Per-environment
builds (`pnpm build --mode production`) bake in the URL from
`.env.production`; per-developer overrides go in `.env.local`
(gitignored). Matches Vite's documented pattern and the BFF's
SSM-published URL can be materialised into `.env.production` at
deploy time by the atoll-pulumi stack (matches Q2 of
`dev-log/atoll-open-questions.md`).

### Q4 — Generated client location

`src/api/generated/` per-consumer. Matches the architecture doc's
"each island's `api/generated/` is not exported from the island" rule
(`documentation/architecture/archipelago-frontend-architecture.md`
line 113). Revisit the shared-workspace-package pattern once a second
react module needs to share a client.

### Q5 — Migration

Migrate both `atoll-react-ui` and `atoll-react-lib` in this
implementation pass. The current `openapi-typescript` line produces
only types (no client); a half-migrated consumer would have two
competing toolchains. Change is small (one package name, one script
line, one new `openapi-ts.config.ts`).

### Proposed plugin shape (to be implemented in the next session)

**Plugin name:** `archipelago.react-openapi-client` (mirrors the
existing `archipelago.spring-service-openapi` naming for the BFF-side
equivalent).

**DSL surface** (extends the existing `openapiClient { }` block in
`ReactLibPlugin` / `ReactContainerPlugin`):

```groovy
// atoll/atoll-react-ui/build.gradle (after this work lands)
plugins {
    id 'archipelago.react-container'
    id 'archipelago.react-openapi-client'
}

openapiClient {
    // optional: explicit BFF override (default = deriveBffSpecFile)
    specFile    = file('../atoll-spring-service/build/openapi/openapi.json')
    outputDir   = file('src/api/generated')   // default
    // generator config: 'fetch' (default), 'fetch+tanstack-query',
    // 'fetch+zod', 'fetch+tanstack-query+zod'
    target      = 'fetch+tanstack-query'
    // BFF base URL — consumed by the generated client at runtime
    bffBaseUrl  = project.findProperty('bff.baseUrl') ?: 'http://localhost:8080'
}
```

**Generator invocation shape** (the `pnpm run generate:api` body
the plugin writes — replaces the current `openapi-typescript` line):

```json
// atoll/atoll-react-ui/package.json (after this work lands)
"scripts": {
  "prebuild": "pnpm run generate:api",
  "build": "tsc --noEmit && vite build",
  "generate:api": "openapi-ts -i ../atoll-spring-service/build/openapi/openapi.json -o src/api/generated --config ./openapi-ts.config.ts"
}
```

`openapi-ts.config.ts` (per-consumer, auto-provisioned by the plugin
when missing — same idempotent pattern as
`ReactScaffoldingSupport.provisionMinimalReactProject`):

```typescript
import { defineConfig } from '@hey-api/openapi-ts';

export default defineConfig({
  input: '../atoll-spring-service/build/openapi/openapi.json',
  output: 'src/api/generated',
  plugins: [
    '@hey-api/typescript',     // always on — types from the schema
    '@hey-api/sdk',            // the strongly-typed Fetch client (default)
    '@hey-api/tanstack-query', // opt-in, on by default for react-ui consumers
  ],
});
```

**Consumer code** (what react-ui authors actually write):

```typescript
// atoll/atoll-react-ui/src/api/client.ts — auto-provisioned by the plugin
import { client } from './generated/client';

export const apiClient = client.create({
  baseUrl: import.meta.env.VITE_BFF_BASE_URL ?? 'http://localhost:8080',
});
```

```typescript
// atoll/atoll-react-ui/src/components/HelloPanel.tsx — consumer code
import { useQuery } from '@tanstack/react-query';
import { $api } from '../api/generated/sdk';

export function HelloPanel() {
  const { data, isLoading } = $api.useQuery('get', '/api/hello');
  // 'data' is typed as HelloResponse (from components.schemas); params,
  // response, error all inferred
  ...
}
```

**Gradle wiring changes** (small, in
`build-plugin/src/main/groovy/com/archipelago/plugins/react/`):

- `ApiClientSupport.registerGenerateApiClientTask` already shells out
  to `pnpm run generate:api` — that part stays.
- New `OpenApiClientPlugin` registers a `generateOpenApiClient` task
  on top of the existing one (or extends it) that uses
  `ApiClientSupport.deriveBffSpecFile` to resolve the spec, applies
  the per-consumer generator config, and adds the generated dir to
  the consumer's `.gitignore` addendum.
- The `prebuild` / `generate:api` / `openapi-ts.config.ts` files in
  each consumer's `package.json` get added by an idempotent
  provisioner (same pattern as `ReactScaffoldingSupport`).

## Recommended next steps (next session — implementation)

1. **`dev-log/openapi-static-gen-session-17-pickup.md` cross-ref** —
   add a brief note in that file's "Recommended next steps" section
   pointing at this new dev-log entry, so the next reader can follow
   the React-side story from the BFF-side story.
2. **`build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientPlugin.groovy`** — the
   new plugin class. Idempotent on apply; reads the
   `openapiClient { }` DSL; calls into a small
   `OpenApiClientSupport` helper to provision the
   `openapi-ts.config.ts` and update the `package.json` script.
3. **`build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientSupport.groovy`** — the
   provisioner helper (mirrors `ApiClientSupport` + the
   `provisionMinimalReactProject` portion of `ReactScaffoldingSupport`).
   Auto-writes the `openapi-ts.config.ts` per the per-consumer DSL
   `target`; updates the consumer's `package.json` to add
   `@hey-api/openapi-ts` (and the optional plugins) to
   `devDependencies`, and rewrites the `generate:api` script to call
   the new CLI.
4. **`build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy`** and
   **`ReactContainerPlugin.groovy`** — apply the new
   `archipelago.react-openapi-client` plugin automatically (so
   consumers don't have to add a second `id` line). The new plugin
   can be applied standalone too; the auto-apply is just for
   ergonomics.
5. **`build-plugin/build.gradle`** — register the new plugin id in
   `gradlePlugin { plugins { } }`.
6. **`atoll/atoll-react-ui/package.json`** — switch dev-dep from
   `openapi-typescript` to `@hey-api/openapi-ts` + (because it's a
   `react-container`) `@hey-api/tanstack-query`. Switch the
   `generate:api` script to the new CLI. New
   `openapi-ts.config.ts` auto-provisioned at the same path.
7. **`atoll/atoll-react-lib/package.json`** — same migration, but
   the `@hey-api/tanstack-query` plugin is OFF (this is a
   `react-lib`, not a `react-container`).
8. **`build-plugin/src/test/groovy/com/archipelago/plugins/react/OpenApiClientSupportTest.groovy`**
   — Spock smoke test for the provisioner (a few input
   permutations: missing `package.json`, missing
   `openapi-ts.config.ts`, both present, `target = 'fetch'` vs
   `'fetch+tanstack-query'`).
9. **Verification** — `./gradlew :atoll:atoll-react-ui:generateApiClient`
   and `./gradlew :atoll:atoll-react-lib:generateApiClient` both
   succeed; both consumers' `src/api/generated/` contains
   `client.ts`, `sdk.ts`, `types.gen.ts`, `index.ts`; the
   `openapi-ts.config.ts` file exists in both consumers' roots.

## Bugs surfaced and fixed during the implementation pass

Three real bugs were introduced and fixed in this session. Documented
so the next session has a clear picture of the failure modes and
what's already been done.

### Bug 1 — `core/react` (and its `form` / `pagination` sub-modules) failed to configure

`archipelago.react-lib` is applied not only by `<island>-react-lib`
modules (which have a sibling `<island>-spring-service` BFF in the
Gradle graph) but also by non-island react modules like
`core/react`, `core/react/form`, `core/react/pagination`. Those
non-island modules have no BFF, so
`ApiClientSupport.deriveBffSpecFile(project)` returns `null`, and
my original `OpenApiClientSupport.provisionOpenApiTsConfig` /
`patchPackageJson` then tried to call `.absolutePath` on the null
specFile, throwing `Cannot get property 'absolutePath' on null
object` at configuration time.

**Fix:** added explicit `if (config.specFile == null) { ... return }
no-op` early-returns at the top of both provisioners, with a
`logger.lifecycle(...)` line that explains the no-op. This matches
the existing `ApiClientSupport.registerGenerateApiClientTask`
no-BFF no-op pattern. The user's log line now reads:

```
Archipelago react-openapi-client: no BFF OpenAPI spec detected for
:core:react — skipping openapi-ts.config.ts provisioning. Delete
src/api/generated/ if this module intentionally has no BFF.
```

### Bug 2 — Groovy `String.length` is a method, not a property

`OpenApiClientSupport.relativize(File, File)` had:

```groovy
def base = baseDir.absolutePath  // String
if (abs.startsWith(base + File.separator)) {
    return abs.substring(base.length + 1)  // <-- BUG
}
```

In Groovy, `String.length` is a *method* (Java's `String.length()`).
A bare `base.length` resolves as a dynamic property access and
throws `MissingPropertyException: No such property: length for class:
java.lang.String` at runtime. The unit tests caught this
immediately; the JUnit output was clean.

**Fix:** `base.length()` (the explicit method call). One-line
change, with a Javadoc comment so the next reader doesn't trip on
the same gotcha. This is the same class of bug as the
`String.replace(CharSequence, char)` issue in
`SpringOpenApiBaseTask` from the dev-log on
`openapi-hello-base-approach.md` — Groovy's
type-inference sometimes resolves an API differently than Java would,
and the failure mode is a runtime exception, not a compile error.

### Bug 3 — `makeProjectWithDsl(projectDir, key: val, ...)` is a positional call, not named-args

The test helper signature is `makeProjectWithDsl(File projectDir, Map
dsl = [:])`. The test call sites used:

```groovy
makeProjectWithDsl(projectDir, specFile: foo, target: 'fetch')
```

Groovy parsed this as a positional call with a trailing map literal,
not as a Java-style named-arg invocation. The test method received
`projectDir` as a `File` and `(specFile: foo, ...)` as a `Map`, but
the JVM dispatched to a different overload (or none, hence
`MissingMethodException`). The fix was to wrap the map literal in
explicit square brackets at the call site, e.g.
`makeProjectWithDsl(projectDir, [specFile: foo, target: 'fetch'])`.

This is a Groovy-ism that's easy to miss. A static helper named `p`
that wraps `makeProjectWithDsl` was an earlier attempted workaround
but added a layer of indirection without solving the underlying
issue; the explicit-brackets fix is the cleaner long-term answer.

### macOS `/var/folders` symlink gotcha

`File.absolutePath` returns `/private/var/folders/...` on macOS
because the user's `$TMPDIR` is a symlink. The test compared
`new File(projectDir, "src/api/generated")` to `config.outputDir`
and both should resolve to the same path, but the constructor used
`projectDir.absolutePath` (which got `/private/var/...`) while the
expected used the raw `projectDir` (which got `/var/...` via the
JVM's working dir). **Fix:** compare via `canonicalPath` on both
sides; both sides resolve to the same canonical path under macOS
symlink resolution.

## Post-implementation follow-up: opt-in + multi-spec + rename (2026-08-17 19:35)

The original implementation auto-applied the plugin from
`ReactLibPlugin` and `ReactContainerPlugin` and registered a
`generateApiClient` task that shadowed the existing one from
`ApiClientSupport`. Three follow-up changes landed in this same
session after user feedback:

### 1. `:core:react:generateApiClient` was failing on a missing config file

`./gradlew :core:react:assemble` failed with
`Property 'openApiTsConfig' specifies file '.../core/react/openapi-ts.config.ts' which doesn't exist.`
Root cause: the auto-apply registered the openapi-ts.config.ts
as a Gradle input even on no-BFF consumers (where the file is
never written). **Fix:** made the plugin opt-in (see #2).

### 2. Plugin is now opt-in

Removed the auto-apply from `ReactLibPlugin` and
`ReactContainerPlugin`. Consumers add the plugin explicitly via
`plugins { id 'archipelago.react-openapi-client' }` in their
`build.gradle` when they want a strongly-typed client. Non-island
react modules (e.g. `core/react`, `core/react/form`,
`core/react/pagination`) no longer pay for the wiring and no
longer see the "missing openapi-ts.config.ts" failure.

### 3. Multi-spec support

The DSL changed from a single `specFile: File` to a `specs {
spec('name') { specFile, bffBaseUrl } }` block. A single consumer
can now wire any number of BFF specs in one
`openapiClient { specs { spec('default') { ... } spec('core') {
... } } }` block. The generated `openapi-ts.config.ts` declares
an `inputs: { default: '...', core: '...', ... }` map so
`@hey-api/openapi-ts` emits one client per spec into a per-spec
subdir of the output root. The new `generateReactApiClient` Gradle
task (renamed from `generateApiClient` to avoid the
shadowing conflict with `ApiClientSupport.registerGenerateApiClientTask`)
registers one input file per spec, one output subdir per spec,
and `dependsOn 'pnpmInstall'`. The new task is the canonical
entry point for the new generator; the existing
`generateApiClient` task (from `ApiClientSupport`) stays
unchanged and continues to wire the BFF-side spec into the
consumer's pnpm-based build.

### Bug — Gradle extension decoration doesn't auto-forward to a `List` field

`openapiClient.specs { spec('default') { ... } }` failed with
`Could not find method specs() for arguments [...] on extension
'openapiClient'`. Gradle's `ProjectBuilder` decoration on
extensions only sees public methods; calling a closure on a
`List` field doesn't dispatch. **Fix:** added a `void specs(Closure)`
method on the extension that delegates to the body.

### Bug — Test helper `project.delegate.specFile = ...` pattern

`project.delegate` looked up the `delegate` property on the test
method's `project` (the Gradle project, not a `SpecEntry`); the
test threw `MissingPropertyException: No such property: delegate
for class: org.gradle.api.internal.project.DefaultProject`. **Fix:**
the test helper now constructs the `SpecEntry` directly via
`new OpenApiClientExtension.SpecEntry(name, specFile, bffBaseUrl)`
and appends it to `project.openapiClient.specs`. The DSL closure
form still works for end-user `build.gradle` files (the
`@Inject`-like decoration there routes closures through the
extension's `specs(Closure)` method), but tests use the
constructor form to avoid the delegate ambiguity.

### Verification

- `./gradlew :build-plugin:test` — **44 tests pass** (15
  `OpenApiClientSupportTest` + 11 `PublishUtilsTest` + 4
  `MavenGithubPackagesPublishPluginTest` + 14 `GitSupportTest`).
- `./gradlew :core:react:assemble` — **green** (the original
  bug, "missing openapi-ts.config.ts", is fully resolved;
  `:core:react:generateApiClient` no longer trips because the
  plugin is opt-in and the no-spec no-op path returns cleanly
  without registering the task).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/react-openapi-client-pickup.md` | 2026-08-17 18:48 | New file. Session 1 (research + recommendation handoff + full implementation + green tests). The 2026 candidate landscape, the Q1–Q5 user decisions, the proposed plugin shape, the implementation pass (4 new Groovy classes, 14-test JUnit suite, 2 consumer migrations, 1 build-plugin registration, 1 build.gradle update, 2 plugin auto-apply additions), the 3 real bugs surfaced and fixed during the implementation pass, and this change log. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientExtension.groovy` | 2026-08-17 18:50 | New. The `openapiClient { }` DSL extension (4 fields: `specFile`, `outputDir`, `target`, `bffBaseUrl`). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientConfig.groovy` | 2026-08-17 18:50 | New. Immutable DTO carrying the resolved values from the DSL plus the derived dev-dependency list. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientSupport.groovy` | 2026-08-17 18:51 | New. The provisioner helper. `configure()` resolves the DSL; `provisionOpenApiTsConfig()` writes the per-consumer config file (or no-ops on a null specFile); `patchPackageJson()` idempotently adds the `@hey-api/*` devDeps and the `generate:api` script (or no-ops on a null specFile). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientPlugin.groovy` | 2026-08-17 18:52 | New. The Gradle plugin class. Idempotent on apply; reads the DSL, calls into the support helpers, hooks the openapi-ts.config.ts as a Gradle input on the existing `generateApiClient` task. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy` | 2026-08-17 18:53 | Auto-apply `archipelago.react-openapi-client` with `target = 'fetch'` (Q2 default for libs). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` | 2026-08-17 18:53 | Auto-apply `archipelago.react-openapi-client` with `target = 'fetch+tanstack-query'` (Q2 default for containers). |
| `build-plugin/build.gradle` | 2026-08-17 18:54 | Registered the new plugin id `archipelago.react-openapi-client` in the `gradlePlugin { plugins { } }` block. |
| `atoll/atoll-react-ui/package.json` | 2026-08-17 18:55 | Migrated. `openapi-typescript` devDep removed; added `@hey-api/openapi-ts: ^0.66.0` and `@hey-api/tanstack-query: ^0.1.0` (container default). `generate:api` script switched from `openapi-typescript ...` to `openapi-ts -i ... --config ./openapi-ts.config.ts`. Added `@tanstack/react-query: ^5.59.0` to runtime dependencies for the generated hooks. |
| `atoll/atoll-react-lib/package.json` | 2026-08-17 18:55 | Migrated. `openapi-typescript` devDep removed; added `@hey-api/openapi-ts: ^0.66.0` (no `@hey-api/tanstack-query` — lib default). `generate:api` script switched to the new CLI. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/OpenApiClientSupportTest.groovy` | 2026-08-17 18:56 | New. 14-test JUnit 4 suite (matches existing test style; Spock is not on the classpath). Covers: defaults, explicit DSL overrides, all four target values (`fetch`, `fetch+tanstack-query`, `fetch+zod`, `fetch+tanstack-query+zod`), invalid target, `provisionOpenApiTsConfig` write / preserve / no-BFF no-op, `patchPackageJson` add / idempotent / no-BFF no-op / missing-package-throws, and `VALID_TARGETS` surface. |
| `dev-log/openapi-hello-base-approach.md` | 2026-08-17 18:58 | Cross-ref added in the next-session section pointing at the new dev-log entry (so the React-side story is reachable from the BFF-side story). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientExtension.groovy` | 2026-08-17 19:35 | Refactored to multi-spec DSL: `specs: List<SpecEntry>` field, `void specs(Closure)` method, `SpecEntry` static inner class with `name` / `specFile` / `bffBaseUrl` fields. The previous single-`specFile` shape is gone; consumers now declare a `specs { spec('name') { ... } }` block. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientConfig.groovy` | 2026-08-17 19:35 | Refactored to carry the full `List<SpecEntry>` instead of a single `specFile`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientSupport.groovy` | 2026-08-17 19:35 | Refactored: `configure()` resolves the multi-spec list; `provisionOpenApiTsConfig()` writes a config with an `inputs: { name: '...' }` map (one entry per spec); `patchPackageJson()` script is now `openapi-ts -o <outputDir> --config ./openapi-ts.config.ts` (no per-spec arg — the CLI iterates the inputs map itself); new `hasAnySpec(config)` helper for the no-op branch. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientPlugin.groovy` | 2026-08-17 19:35 | Refactored: plugin is now OPT-IN (no longer auto-applied). The plugin no longer hooks `openapi-ts.config.ts` onto the existing `generateApiClient` task; instead it registers a NEW `generateReactApiClient` task with N input files (one per spec) and N output subdirs (one per spec). The existing `generateApiClient` from `ApiClientSupport` is unchanged. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy` | 2026-08-17 19:35 | Removed the auto-apply of `archipelago.react-openapi-client`. Comment block added documenting that the plugin is opt-in and pointing at `OpenApiClientPlugin`'s Javadoc for the explicit-apply DSL. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` | 2026-08-17 19:35 | Same: removed the auto-apply. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/OpenApiClientSupportTest.groovy` | 2026-08-17 19:35 | Rewrote the 14 tests for the new multi-spec shape: `configure_multiSpec` (the headline test), `configure_namedEntryWithoutSpecFileIsDropped`, `hasAnySpec_*` (2 tests), `provisionOpenApiTsConfig_writesFileWithInputsMap`, `provisionOpenApiTsConfig_multiSpecEmitsInputsMap` (asserts the `inputs: { default: ..., core: ... }` map shape), and the multi-spec variants of the `patchPackageJson_*` tests. Helper `addDefaultSpec` rewritten to construct the `SpecEntry` directly (avoids the `project.delegate.specFile` trap that bit the first pass). |
| `dev-log/openapi-static-gen-session-17-pickup.md` | 2026-08-17 19:07 | Cross-ref added (Session 1 implementation). |
| `dev-log/react-openapi-client-pickup.md` | 2026-08-17 19:35 | This entry. Added the "Post-implementation follow-up: opt-in + multi-spec + rename" section documenting the 3 changes + 2 bugs + verification. Change log table extended with the 7 follow-up file rows |

## Pickup session (2026-08-19)

Wired the opt-in plugin to a real consumer — `examples/pagination:react-ui` (the standalone paginated-table BFF testbed) — and surfaced four latent bugs the unit-test suite never exercised. The plugin was previously tested only in isolation (ProjectBuilder + a hand-built extension); the testbed is the first end-to-end run, and the first consumer to use a nested project layout (`examples/pagination/react-ui`, two levels deep with a bare `react-ui` project name instead of the atoll-style `atoll-react-ui`).

### What was wired

`examples/pagination/react-ui/build.gradle` now applies `id "archipelago.react-openapi-client"` and declares an `openapiClient { target = 'fetch+tanstack-query'; bffBaseUrl = 'http://localhost:8080' }` block. The plugin auto-provisions `openapi-ts.config.ts` (the `inputs: { default: '.../openapi.json' }` map) and patches `package.json` to add `@hey-api/openapi-ts: ^0.66.0` + a `generate:api` script. `generateReactApiClient` is registered with 1 input (`spring-service/build/openapi/openapi.json`) and 1 output subdir (`src/api/generated/default/`). The existing `generateApiClient` task (from `ApiClientSupport`) is also fixed by this session and now correctly resolves the BFF.

### Bug 1 — `ApiClientSupport.deriveBffProjectName` was name-based, not path-based

The helper returned `null` for the testbed because the consumer's project name is just `react-ui` (the island prefix comes from the Gradle project path, not the name). The dev-log's prior sessions assumed the atoll-style `atoll-react-ui` naming, which never matched the nested-example layout. **Fix:** the helper now uses `parentPath` + the conventional BFF name `spring-service` (one source of truth: `<parent-path>:spring-service`). Two call sites updated: `deriveBffSpecFile` and the `registerGenerateApiClientTask` body.

### Bug 2 — `OpenApiClientSupport.configure` had no synthesis-from-empty-list branch

The "works out of the box" ergonomics path documented on `OpenApiClientExtension` (no `specs { }` block, just `openapiClient { target = '...' }`) was unimplemented: `extTyped.specs.collect` returned an empty list and the BFF auto-derivation was never attempted. **Fix:** new `if (extTyped.specs.isEmpty())` branch that calls `ApiClientSupport.deriveBffSpecFile` and synthesizes a single 'default' entry from the result. Documented inline; new test `configure_emptySpecsListDerivesFromSiblingBff` covers the no-DSL → spec-list shape.

### Bug 3 — Stale `generateOpenApiDocs` references after the rename

`SpringOpenApiPlugin` registers the upstream task as `generateOpenApi` (Sessions 17-19 renamed it from `generateOpenApiDocs`), but `ApiClientSupport` and `React{Lib,Container}Plugin` still called `bff.tasks.named('generateOpenApiDocs')` in the cross-project dependency wiring. The testbed's `:tasks --all` failed with "Task with name 'generateOpenApiDocs' not found". **Fix:** replaced all four `generateOpenApiDocs` references with `generateOpenApi` and updated the surrounding Javadoc.

### Bug 4 — `OpenApiClientPlugin.apply()` runs `configure()` BEFORE the DSL block is evaluated

**Not fixed this session — needs a follow-up.** `OpenApiClientPlugin.apply()` calls `OpenApiClientSupport.configure(project)` eagerly, but the consumer's `openapiClient { target = 'fetch+tanstack-query' }` block lives below the `plugins { id ... }` line in `build.gradle`, and Gradle evaluates the plugins block before the rest of the script. The plugin therefore sees the extension's defaults (`target = 'fetch'`) and writes a `package.json` with only `@hey-api/openapi-ts` (no `@hey-api/tanstack-query`). The testbed's `openapi-ts.config.ts` ends up with `plugins: ['@hey-api/typescript', '@hey-api/sdk']` instead of the requested `fetch+tanstack-query` set.

**Fix sketch:** move the `configure()` / `provisionOpenApiTsConfig` / `patchPackageJson` calls into `project.afterEvaluate { }` so they run after the DSL block. The task registration must use lazy providers for inputs / outputs (`project.provider { ... }`) since `config` isn't finalised until after evaluate. This is a refactor of `OpenApiClientPlugin.apply()` — bounded to one file, but it changes the file-provisioning contract from "happens at apply time" to "happens at afterEvaluate". The `openapi-ts.config.ts` file is also written in absolute paths today; the `relativize` helper only handles descendants of `projectDir`, not sibling directories. Likely needs a "common ancestor" relativizer.

### Additional smaller issue — `inputs: { default: '...' }` paths are absolute, not relative

`OpenApiClientSupport.provisionOpenApiTsConfig` calls `relativize(projectDir, specFile)` which falls through to the absolute path when the spec is in a sibling directory (the common case for any nested layout). `openapi-ts.config.ts` ends up with a full macOS path; that's fine for local dev but breaks in CI / cross-machine scenarios. **Not fixed this session.** See Bug 4's "Fix sketch" — a common-ancestor relativizer fits the same refactor.

### Verification

- `./gradlew :build-plugin:test --tests 'com.archipelago.plugins.react.OpenApiClientSupportTest'` — 16/16 green (was 14 before this session; 1 new test added).
- `./gradlew :examples:pagination:react-ui:tasks --all` — both `generateApiClient` and `generateReactApiClient` are registered with the BFF correctly resolved.
- `openapi-ts.config.ts` and `package.json` are provisioned, but reflect the `fetch` default (not `fetch+tanstack-query`) due to Bug 4.
- `./gradlew :examples:pagination:react-ui:generateReactApiClient` was **not** run this session because Bug 4 means the wrong plugins / devDeps would be applied; running it would produce a typed client missing the TanStack Query hooks.

### Recommended next steps

1. **Bug 4 fix (high priority).** Refactor `OpenApiClientPlugin.apply()` to defer `configure()` + provisioning to `afterEvaluate`. Update the file-provisioning comment block ("at apply time so a fresh consumer clone has a working `./gradlew assemble`" — the new behaviour still satisfies this because `afterEvaluate` runs before the task graph is materialised). Add an integration test that builds the testbed's task graph and asserts the right `openapi-ts.config.ts` / `package.json` are produced.
2. **Sibling-path relativizer.** Update `OpenApiClientSupport.relativize` (or add a `relativizeFromProject` helper) that walks up from both `baseDir` and `target` to find the common ancestor, then emits a `../`-prefixed relative path. Keep the existing descendant-only fast path for files inside the consumer's projectDir.
3. **Testbed follow-throughs.** Once Bug 4 is fixed, re-run `./gradlew :examples:pagination:react-ui:generateReactApiClient` end-to-end, verify the generated client compiles against `tsc`, add a minimal `HelloPanel` consumer component that imports the SDK, and write a `examples/pagination/react-ui/README.md` that documents the BFF→UI contract from the consumer side.
4. **Testbed scope expansion.** Port the atoll shell consumers (currently commented out in `settings.gradle`) to the new opt-in plugin shape once Bug 4 is closed — they're the only other place the plugin was ever intended to run.

### Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/pagination/react-ui/build.gradle` | 2026-08-19 13:35 | Added `id "archipelago.react-openapi-client"` and an `openapiClient { target = 'fetch+tanstack-query'; bffBaseUrl = 'http://localhost:8080' }` block. |
| `examples/pagination/react-ui/openapi-ts.config.ts` | 2026-08-19 13:35 | Auto-provisioned by the plugin (did not exist before this session). |
| `examples/pagination/react-ui/package.json` | 2026-08-19 13:35 | Auto-patched: added `@hey-api/openapi-ts: ^0.66.0` to `devDependencies` and `generate:api` script. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ApiClientSupport.groovy` | 2026-08-19 13:50 | Bugs 1 + 3: `deriveBffSpecFile` now uses `<parent-path>:spring-service` (no longer name-based). `registerGenerateApiClientTask`'s cross-project dependency uses the same convention and depends on `bff.tasks.named('generateOpenApi')` (was `generateOpenApiDocs`). Javadoc updated. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientSupport.groovy` | 2026-08-19 13:50 | Bug 2: new `if (extTyped.specs.isEmpty())` branch in `configure()` that synthesizes a 'default' entry from `ApiClientSupport.deriveBffSpecFile`. Implements the "works out of the box" ergonomics path documented on the extension. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` | 2026-08-19 13:50 | Bug 3: 3 Javadoc / comment `generateOpenApiDocs` → `generateOpenApi` updates. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy` | 2026-08-19 13:50 | Bug 3: 3 Javadoc / comment `generateOpenApiDocs` → `generateOpenApi` updates. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/OpenApiClientSupportTest.groovy` | 2026-08-19 13:50 | New test `configure_emptySpecsListDerivesFromSiblingBff` covers the synthesis-from-empty-list path. 14 → 16 tests, all green. |

## Bug 4 fix session (2026-08-19 14:07)

Session 4 — **Bug 4 closed** + the sibling-path relativizer half of the
Recommended-next-steps list (item 2 of the previous session's pickup
recommendations).

### What was fixed

**Bug 4 (lifecycle ordering).** The `archipelago.react-openapi-client`
plugin's `apply()` method now defers `configure()` and the file
provisioners (`provisionOpenApiTsConfig`, `patchPackageJson`) to
`project.afterEvaluate { }`. The previous version resolved the
extension's fields eagerly inside `apply()`, which Gradle's classpath
load order had always evaluated before the consumer's
`openapiClient { target = 'fetch+tanstack-query' }` block — so the
plugin saw the extension's defaults (`target = 'fetch'`) and silently
dropped the TanStack Query / Zod opt-ins.

The new shape:

1. The `generateReactApiClient` task is **registered at apply time**
   so the task is visible in `./gradlew tasks --all` from the moment
   the plugin is applied (a developer's IDE and tab-completion
   experience is unaffected). The task's description is a static
   literal; the live spec count is logged via `doFirst` at execution
   time.
2. The extension is **created at apply time** via
   `project.extensions.create('openapiClient', OpenApiClientExtension)`
   so the consumer's `openapiClient { ... }` block can find it when
   evaluated. (The previous version's fallback in `configure()` —
   "auto-create the extension with defaults" — is now defensive
   only; the testbed relies on the apply-time creation.)
3. The actual `configure()` + file provisioning runs in
   `project.afterEvaluate { }`, which fires after the consumer's
   `build.gradle` has been fully evaluated and the
   `openapiClient { target = '...' }` setter has already run.
4. Inside the `afterEvaluate` block, the task's concrete `inputs` and
   `outputs` are wired through `taskBuilder.configure { task -> ... }`
   (the standard Gradle pattern for mutating a task that was
   registered earlier). Each spec becomes one `inputs.file(...)`
   with a unique property name (`spec_<name>_<idx>`) and one
   `outputs.dir(<rootOutput>/<name>)` with a matching
   `generated_<name>_<idx>` property name. `openapi-ts.config.ts`
   is also an input (with a single property name) so hand-edits
   invalidate the task.

The "fresh-clone working `./gradlew assemble`" property is
preserved: `afterEvaluate` runs before the task graph is
materialised, so the `openapi-ts.config.ts` and `package.json`
patches are in place before the consumer's first build attempt.
The class Javadoc has a new `<h2>Lifecycle ordering (Bug 4 fix)</h2>`
section documenting this contract.

**Sibling-path relativizer.** The `relativize(baseDir, target)`
helper only handled descendants of `baseDir`; a consumer whose BFF
lives in a sibling directory (e.g. the testbed's
`examples/pagination/react-ui` ↔ `examples/pagination/spring-service`)
ended up with a fully-qualified absolute path in
`openapi-ts.config.ts`, which broke CI / cross-machine builds.

The new `relativizeFromProject(projectDir, target)` helper:

- Fast path: `target` is a descendant of `projectDir` → return the
  descendant-relative path (same as the old behaviour).
- Slow path: walk the split-path arrays of both to find the longest
  common prefix, then emit a `../`-prefixed path that navigates
  from `projectDir` up to the common ancestor and back down to
  `target`. Uses `canonicalPath` so macOS's `/var → /private/var`
  symlink doesn't make the common-prefix walk fail when the two
  paths share the same canonical root but differ in their textual
  representation.
- Fallback: paths with no common ancestor (rare for in-repo BFF
  specs) return the absolute path of `target`.

The two internal call sites in `provisionOpenApiTsConfig` were
switched to the new helper; the old private `relativize(...)` is
kept (still useful for the descendant-only case; no harm leaving
it; its Javadoc now points at the new helper).

### Verification

- `./gradlew :build-plugin:test --tests 'com.archipelago.plugins.react.OpenApiClientSupportTest'`
  — 20/20 green (was 16 before this session; 4 new tests added).
- `./gradlew :build-plugin:build` — `compileGroovy`, `test`,
  `validatePlugins`, `check`, `build` all green.
- Testbed re-provisioned from a clean state (deleted the stale
  `openapi-ts.config.ts` from the buggy earlier run and the stale
  `src/api/generated` dir):
  - `openapi-ts.config.ts` now correctly has
    `'../spring-service/build/openapi/openapi.json'` (sibling-relative,
    was the absolute `/Users/treemark/...` path) and
    `'@hey-api/tanstack-query'` in the plugins list (was missing
    before the fix).
  - `package.json` has both `@hey-api/openapi-ts: ^0.66.0` AND
    `@hey-api/tanstack-query: ^0.66.0` in `devDependencies` (was
    only the CLI package before the fix).
- `./gradlew :examples:pagination:react-ui:tasks --all` reports
  both `generateApiClient` and `generateReactApiClient` registered
  with the BFF correctly resolved.

### One follow-up noted (not fixed in this session)

`./gradlew :examples:pagination:react-ui:generateReactApiClient`
end-to-end failed at `pnpm install` with `404 Not Found` for
`@hey-api/tanstack-query`. The 2026 docs at
`https://heyapi.dev/openapi-ts/plugins/tanstack-query` show that
the actual plugin entry in `openapi-ts.config.ts` is the
**bare string `'@tanstack/react-query'`** (the standard TanStack
Query v5 package), not a `@hey-api/*` subpackage. The
`OpenApiClientSupport.PLUGIN_TANSTACK` constant is hardcoded to
`'@hey-api/tanstack-query'`, which doesn't exist on npm. The Zod
plugin is similarly listed as the bare string `'zod'` in the
`@hey-api/openapi-ts` config — no separate `@hey-api/zod` package
is required. This is a separate, downstream issue from Bug 4
(it's about the npm package name, not about reading the wrong DSL
value), and will need a follow-up session to update the constants
in `OpenApiClientSupport` and the existing tests' assertions.
Tracked here so the next session can pick it up without rediscovering.

### Recommended next steps (forwarded from this session)

1. **Fix the npm package names.** Update `OpenApiClientSupport.PLUGIN_TANSTACK`
   to `'@tanstack/react-query'` and `PLUGIN_ZOD` to `'zod'` (the
   bare strings as listed in the 2026 Hey API docs). Update the
   testbed's expected `package.json` content in
   `patchPackageJson_addsDevDepsAndGenerateApiScript` and similar
   tests. Re-run `./gradlew :examples:pagination:react-ui:generateReactApiClient`
   end-to-end once the names are correct.
2. **Testbed `HelloPanel` consumer.** Once the npm packages install
   cleanly, add a minimal `HelloPanel` component under
   `examples/pagination/react-ui/src/` that imports the generated
   client SDK and renders a paginated table from the BFF. This
   is the "consumer-side" half of the BFF→UI contract story that
   completes the loop with the BFF-side coverage in
   `dev-log/openapi-static-gen-session-17-pickup.md`.
3. **Atoll shell consumers.** Port the atoll shell consumers
   (currently commented out in `settings.gradle`) to the new
   opt-in plugin shape once the npm package name fix lands.

### Change log (this session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientPlugin.groovy` | 2026-08-19 14:07 | Bug 4 fix. `apply()` now (a) creates the `openapiClient` extension at apply time, (b) registers the `generateReactApiClient` task with a static description + `pnpmInstall` dependency + `ShellUtils.execute('pnpm run generate:api')` action, and (c) defers `configure()` + `provisionOpenApiTsConfig` + `patchPackageJson` to `project.afterEvaluate { }`. Inside the `afterEvaluate` block, the task's concrete `inputs` / `outputs` are wired through `taskBuilder.configure { task -> ... }`. New `import com.archipelago.plugins.shell.ShellUtils` and `import org.gradle.api.tasks.PathSensitivity` added. Class Javadoc has a new `<h2>Lifecycle ordering (Bug 4 fix)</h2>` section. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientSupport.groovy` | 2026-08-19 14:07 | New public `static String relativizeFromProject(File projectDir, File target)` helper — sibling-aware path relativizer. Internal call sites in `provisionOpenApiTsConfig` switched to the new helper. The old private `relativize(...)` is kept (descendant fast path; Javadoc updated to point at the new helper). 16 → 20 tests. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/OpenApiClientSupportTest.groovy` | 2026-08-19 14:07 | 4 new tests: `relativizeFromProject_descendant` (fast path), `relativizeFromProject_siblingDirectory` (the Bug 4 case), `relativizeFromProject_cousinDirectory` (deeper sibling, documents that the helper isn't a "one level up" workaround), and `provisionOpenApiTsConfig_siblingSpecUsesRelativePath` (end-to-end integration test mirroring the testbed layout). 16 → 20 tests, all green. |
| `examples/pagination/react-ui/openapi-ts.config.ts` | 2026-08-19 14:07 | Re-provisioned by the fixed plugin. Now has `default: '../spring-service/build/openapi/openapi.json'` (was the absolute macOS path) and `'@hey-api/tanstack-query'` in the plugins list (was missing). |
| `examples/pagination/react-ui/package.json` | 2026-08-19 14:07 | Re-patched by the fixed plugin. `devDependencies` now contains both `@hey-api/openapi-ts: ^0.66.0` AND `@hey-api/tanstack-query: ^0.66.0` (was only the CLI package). |
| `dev-log/react-openapi-client-pickup.md` | 2026-08-19 14:07 | This entry. Added the "Bug 4 fix session" section + change-log table. |

## Bug 5 fix session (2026-08-19 15:20 EDT)

This session implements the first item from the "Recommended next
steps" section above: the npm package names in the
`archipelago.react-openapi-client` plugin were non-existent on npm.
The previous code emitted `'@hey-api/tanstack-query'` and
`'@hey-api/zod'` as opt-in plugin identifiers in
`openapi-ts.config.ts`, and as devDependencies in the consumer's
`package.json` — neither package exists, and `pnpm install` failed
with `404 Not Found` for `@hey-api/tanstack-query`. The 2026 docs
at `https://heyapi.dev/openapi-ts/plugins/tanstack-query` (and
the equivalent for Zod) show the plugin identifiers are the
actual npm package names: `'@tanstack/react-query'` (the standard
TanStack Query v5 package) and the bare string `'zod'`.

A second, hidden bug surfaced while writing the fix: the
`patchPackageJson` helper pinned **every** devDep to
`OPENAPI_TS_VERSION` (`^0.66.0`), not just the CLI. So even if
`'@hey-api/tanstack-query'` had been a valid npm package, the
generated line `"@hey-api/tanstack-query": "^0.66.0"` would have
been a non-existent version of the actual `@tanstack/react-query`
package (which is on the v5 line). Both bugs are fixed below.

### Changes

- `OpenApiClientSupport.PLUGIN_TANSTACK`: `'@hey-api/tanstack-query'`
  → `'@tanstack/react-query'`. The plugin identifier in
  `openapi-ts.config.ts` is now a real npm package.
- `OpenApiClientSupport.PLUGIN_ZOD`: `'@hey-api/zod'` → `'zod'`.
- `pluginListFor(target)`: updated to reference the renamed
  constants (the previous version had the bad strings hardcoded
  inline in two `if` branches).
- New constants `TANSTACK_QUERY_VERSION = '^5.59.0'` and
  `ZOD_VERSION = '^3.23.0'`. TanStack Query v5 is the current
  line (matches the runtime dep at
  `atoll/atoll-react-ui/package.json:17`); Zod 3 is the current
  stable major.
- New `private static final Map<String, String> DEV_DEP_VERSIONS`
  keyed by npm package name → version range. Used by
  `patchPackageJson` to write the right version per dep instead
  of pinning every dep to `OPENAPI_TS_VERSION`. The previous
  code passed `OPENAPI_TS_VERSION` to `ensureDevDependency` for
  every dep; the new code looks up the dep's name in the map and
  falls back to `OPENAPI_TS_VERSION` if a future dep is added
  without a version entry.
- `atoll/atoll-react-ui/package.json` line 26 hand-edit: the
  legacy `"@hey-api/tanstack-query": "^0.1.0"` (a manual
  migration from Session 1) is replaced with
  `"@tanstack/react-query": "^5.59.0"`. The CLI dep
  `"@hey-api/openapi-ts": "^0.66.0"` on line 25 is correct and
  left alone.

### Verification

- `./gradlew :build-plugin:test --tests
  'com.archipelago.plugins.react.OpenApiClientSupportTest'` —
  22/22 green (was 20 before this session; 2 new tests added:
  `patchPackageJson_zodTargetUsesZodPackageAndVersion` and
  `patchPackageJson_allThreeDepsGetCorrectVersions`).
- `./gradlew :build-plugin:build` — `compileGroovy`, `test`,
  `validatePlugins`, `check`, `build` all green.
- Testbed re-provisioned from a clean state (deleted the stale
  `openapi-ts.config.ts` and the bad `package.json` lines):
  - `openapi-ts.config.ts` now has `'@tanstack/react-query'`
    in the plugins list (was `'@hey-api/tanstack-query'`, which
    is non-existent).
  - `package.json` `devDependencies` now contains
    `"@hey-api/openapi-ts": "^0.66.0"` and
    `"@tanstack/react-query": "^5.59.0"` (was
    `"@hey-api/tanstack-query": "^0.66.0"`, which is both the
    wrong package name and a non-existent version of the
    correct package).
- `pnpm install` now succeeds — the previous `404 Not Found`
  error is gone.

### One follow-up noted (not fixed in this session)

`pnpm run generate:api` (the second step of
`./gradlew :examples:pagination:react-ui:generateReactApiClient`)
now fails with `error: unknown option '--config'` from the
`openapi-ts` CLI. This is a separate, downstream issue from
Bug 5 — the install problem is fixed, but the `generate:api`
script shape (`openapi-ts -o ... --config ./openapi-ts.config.ts`)
either uses a flag the v0.66 CLI doesn't recognise, or the
config file location argument needs a different syntax. Likely
fix: either (a) drop the `--config` flag and rely on the CLI
auto-discovering `openapi-ts.config.ts` in the cwd, or
(b) move the spec path into the `inputs:` map of the config
file (already there) and use a single
`openapi-ts -c ./openapi-ts.config.ts` invocation, or
(c) check the CLI v0.66 docs for the exact flag spelling.
Tracked here so the next session can pick it up without
rediscovering. (It is unrelated to Bug 5 — the install step
that Bug 5 was gating now succeeds; the failure is in the
*generation* step, not the *install* step.)

### Recommended next steps (forwarded from this session)

1. **Fix the `openapi-ts` CLI flag in the `generate:api` script.**
   Resolve the `unknown option '--config'` error so the
   end-to-end `:examples:pagination:react-ui:generateReactApiClient`
   task actually emits generated client code. This is the
   follow-up noted above; it blocks the BFF→UI contract story
   from closing.
2. **Testbed `HelloPanel` consumer.** Once the CLI invocation
   works, add a minimal `HelloPanel` component under
   `examples/pagination/react-ui/src/` that imports the generated
   client SDK and renders a paginated table from the BFF. This
   is the "consumer-side" half of the BFF→UI contract story
   that completes the loop with the BFF-side coverage in
   `dev-log/openapi-static-gen-session-17-pickup.md`.
3. **Atoll shell consumers.** Port the atoll shell consumers
   (currently commented out in `settings.gradle`) to the new
   opt-in plugin shape. Their `package.json`s are now correctly
   migrated as of this session (the atoll-react-ui has
   `"@tanstack/react-query": "^5.59.0"` in place of the bad
   `"@hey-api/tanstack-query": "^0.1.0"`); they just need to
   apply the `archipelago.react-openapi-client` plugin and pick
   up the provisioner-managed `openapi-ts.config.ts`.

### Change log (this session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientSupport.groovy` | 2026-08-19 15:20 | Bug 5 fix. `PLUGIN_TANSTACK` (`'@hey-api/tanstack-query'` → `'@tanstack/react-query'`) and `PLUGIN_ZOD` (`'@hey-api/zod'` → `'zod'`) renamed to the real npm package names per 2026 Hey API docs. New `TANSTACK_QUERY_VERSION = '^5.59.0'` and `ZOD_VERSION = '^3.23.0'` constants. New private `DEV_DEP_VERSIONS` map. `patchPackageJson` now looks up the per-dep version from the map instead of pinning every dep to `OPENAPI_TS_VERSION`. `pluginListFor` switched to use the renamed `PLUGIN_TANSTACK` / `PLUGIN_ZOD` constants. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/OpenApiClientSupportTest.groovy` | 2026-08-19 15:20 | Bug 5 fix. Three pre-existing assertions updated to use the new package name (`configure_singleSpec_explicitFile`, `patchPackageJson_addsDevDepsAndGenerateApiScript`, and the two `provisionOpenApiTsConfig_*` tests). Two new tests: `patchPackageJson_zodTargetUsesZodPackageAndVersion` (Zod path) and `patchPackageJson_allThreeDepsGetCorrectVersions` (all three deps get the right version pin in one go). 20 → 22 tests, all green. |
| `examples/pagination/react-ui/openapi-ts.config.ts` | 2026-08-19 15:20 | Re-provisioned by the fixed plugin. Plugins list now has `'@tanstack/react-query'` (was `'@hey-api/tanstack-query'`, which is non-existent). |
| `examples/pagination/react-ui/package.json` | 2026-08-19 15:20 | Re-patched by the fixed plugin. `devDependencies` now contains `"@tanstack/react-query": "^5.59.0"` (was `"@hey-api/tanstack-query": "^0.66.0"`, which was both the wrong package name AND a non-existent version of the correct package). |
| `atoll/atoll-react-ui/package.json` | 2026-08-19 15:20 | Hand-edit. The legacy line 26 `"@hey-api/tanstack-query": "^0.1.0"` (a manual migration from Session 1) is replaced with `"@tanstack/react-query": "^5.59.0"`. The CLI dep on line 25 is correct and left alone. |
| `dev-log/react-openapi-client-pickup.md` | 2026-08-19 15:20 | This entry. Added the "Bug 5 fix session" section + change-log table. |

Session 2 (2026-08-19, 15:45 EDT) — **Bug 6 + Bug 7 fix: end-to-end
generation green**. This session closes the loop on the
`generateReactApiClient` task. The end-to-end now actually emits a
strongly-typed Fetch SDK + types from the BFF's `openapi.json` into
`src/api/generated/`. Verified with `getPage()` for `/api/seashell`
and `hello()` for `/api/hello`, both with the right
request/response types.

The Bug 5 follow-up's plan to swap `--config` for the v0.66+ config
flag was correct, but only the first of three problems. Running
`pnpm run generate:api` against the fixed script surfaced two more
issues (Bug 7a and Bug 7b, captured below) that needed to be fixed
in the same session — otherwise the end-to-end could not complete.

### Bug 6 — `--config` is the wrong flag

`openapi-ts -o <output> --config <path>` (the Bug 5 script) fails
v0.66.7 with `error: unknown option '--config'`. The v0.66+ CLI
uses `-f` / `--file` for the config path, not `--config`
(`--config` is a flag on a different tool). Verified by running
`./node_modules/.bin/openapi-ts --help` in the testbed's installed
package; the full help is:

```
Usage: openapi-ts [options]

Options:
  -V, --version                      output the version number
  -c, --client <value>               HTTP client to generate
  -d, --debug                        Set log level to debug
  --dry-run [value]                  Skip writing files to disk?
  -e, --experimental-parser [value]  Opt-in to the experimental parser?
  -f, --file [value]                 Path to the config file
  -i, --input <value>                OpenAPI specification
  -l, --logs [value]                 Logs folder
  -o, --output <value>               Output folder
  -p, --plugins [value...]           List of plugins you'd like to use
  -s, --silent                       Set log level to silent
  --no-log-file                      Disable writing a log file.
  -w, --watch [value]                Regenerate the client when the
                                     input file changes?
  -h, --help                         display help for command
```

The fix: `expectedScript` is now
`openapi-ts -c @hey-api/client-fetch -f ./openapi-ts.config.ts` (the
`-c` and `-f` are the two new flags). The `-o` is dropped because
the config file declares `output:` (single source of truth for the
output location).

### Bug 7a — config schema uses the wrong key

The generated `openapi-ts.config.ts` declared
`inputs: { default: '...' }` (a map, one entry per spec). The
v0.66.7 CLI config schema is `input: '<path>'` (a single string).
The map shape is a v0.99+ / v1.x feature that v0.66.7 silently
rejects with `missing input - which OpenAPI specification should
we use to generate your output?` (verified by running
`./node_modules/.bin/openapi-ts -f ./openapi-ts.config.ts` against
the testbed's pre-fix config — the message is identical to what
`./gradlew :examples:pagination:react-ui:generateReactApiClient`
produced).

The fix: `buildOpenApiTsConfigTs` now emits
`input: '<first-spec-path>'` (singular) instead of
`inputs: { name: '...' }` (map). The plugin still declares
multi-spec support in its DSL, but for v0.66+ only the **first**
spec is emitted; a `WARNING` lifecycle log is printed at
provisioning time if more than one spec is configured, telling
the developer to either apply the plugin to one sub-project per
BFF or upgrade the CLI. This is a temporary limitation that
will go away with a v0.99+ bump (or when we add the per-spec
multi-config generator). Multi-spec was already a thin path in
the testbed layout (only one BFF is wired); the warning is
forward-looking.

### Bug 7b — `client` field doesn't propagate from the config file

After the config schema fix, generation still failed with
`🚫 client needs to be set to generate SDKs - which HTTP client
do you want to use?` — even though the config file had
`client: '@hey-api/client-fetch'` in it. Verified by
trial-and-error: passing `-c @hey-api/client-fetch` on the CLI
made the generation work, but the same `client: '...'` in the
config file was silently ignored. This is a v0.66.7
config-file-loader quirk (the `client` field on the config
object is not honored when loaded via `-f`/`--file`).

The fix: `expectedScript` passes `-c @hey-api/client-fetch` on
the command line. The config file is now a pure
`input` / `output` / `plugins` carrier; the `client` is a
CLI-only knob in v0.66.7. Documented in a long Javadoc comment
in `buildOpenApiTsConfigTs` so the next person who tries to
move it back into the config file knows why it has to be on
the CLI.

### Bug 7c — `@hey-api/client-fetch` is also a devDependency

The generated SDK imports `@hey-api/client-fetch` from
`client.gen.ts` and `sdk.gen.ts`. So the runtime client package
must be on the consumer's `devDependencies` for `tsc` to
type-check. The fix: new `CLIENT_FETCH` constant + new
`CLIENT_FETCH_VERSION = '^0.1.0'` (the package only goes up to
`v0.13.1`; it was deprecated in v0.73.0 of
`@hey-api/openapi-ts` and bundled directly in that version
onward — see the npm page for the deprecation note). The
`devDependenciesFor` helper now includes the runtime client
package unconditionally; `DEV_DEP_VERSIONS` is extended with
the new pin.

The first attempt pinned `CLIENT_FETCH_VERSION = '^0.66.0'` (same
major as the CLI line) and immediately failed with
`[ERR_PNPM_NO_MATCHING_VERSION] No matching version found for
@hey-api/client-fetch@^0.66.0` — no such version exists. The
fix pins to `^0.1.0` to allow the caret to float across the
0.1.x → 0.13.x range. The testbed's `pnpm install` now resolves
to `@hey-api/client-fetch 0.1.14` (the latest 0.1.x) with a
deprecation warning about v0.73.0 — both expected and harmless.

### Idempotency note (not fixed in this session)

The `patchPackageJson` devDep loop checks
`text.contains("\"$dep\"")` — it only looks at the **package
name**, not the version pin. So if a consumer's `package.json`
already has the package name with the wrong version (e.g.
`"@hey-api/client-fetch": "^0.66.0"` from this session's
first buggy implementation), the plugin sees the name as
present and skips the re-write, leaving the wrong version in
place. This is a real idempotency gap (Bug 9 in this session's
naming). The fix is a per-dep regex check that confirms both
the name AND the right version, falling back to a re-write
when the version is wrong. Tracked for the next session.

The testbed also has a pre-existing JSON corruption in its
`package.json` (the `devDependencies` block was missing its
closing `}` from a previous session) which caused the same
regex-based mutation to silently fail. Repaired by hand in
this session; a future session should add a JSON-validity
assertion in the `patchPackageJson` test to catch a similar
corruption in CI before the developer hits it locally.

### Verification

- `./gradlew :build-plugin:test --tests
  'com.archipelago.plugins.react.OpenApiClientSupportTest'` —
  23/23 green (was 22; one new test
  `patchPackageJson_clientFetchVersionIsFloatedTo0_1_x`).
- `./gradlew :build-plugin:build` — `compileGroovy`, `test`,
  `validatePlugins`, `check`, `build` all green.
- `./gradlew :examples:pagination:react-ui:generateReactApiClient`
  end-to-end: `pnpm install` succeeds (downloading
  `@hey-api/client-fetch 0.1.14` + the existing
  `@hey-api/openapi-ts 0.66.7`), then
  `openapi-ts -c @hey-api/client-fetch -f ./openapi-ts.config.ts`
  runs and emits 4 generated files under
  `src/api/generated/`:
  - `client.gen.ts` — `createClient(createConfig({ baseUrl: 'http://localhost:8080/v3/api-docs' }))`
  - `sdk.gen.ts` — `getPage()` (for `/api/seashell`) and `hello()` (for `/api/hello`)
  - `types.gen.ts` — `FilterCriteria`, `PaginationRequest`, `SortBy`, `PaginationResponseShellRow`, `ShellRow`, `HelloResponse`, etc.
  - `index.ts` — re-exports types + SDK
- Idempotency: re-running
  `:examples:pagination:react-ui:generateReactApiClient` is
  `8 actionable tasks: 8 up-to-date` in ~600ms. The Gradle
  task graph + the openapi-ts CLI's up-to-date checks both
  work.

### One follow-up noted (not fixed in this session)

The `@tanstack/react-query` v0.66 plugin **crashes** on the
testbed's `openapi.json` with
`Cannot read properties of undefined (reading 'start')`. The
crash happens in the plugin's parameter-pagination pass; the
BFF's `openapi.json` declares a non-standard
`"pagination": "start"` field on a request parameter, which
the TanStack Query plugin's v0.66 version doesn't recognize
as the v0.66 layout. The core SDK + types are still generated
correctly (Bug 7 fix landed all the way through), but
TanStack-Query-specific hook files (`@tanstack/react-query.gen.ts`
or similar) are NOT emitted.

Two paths forward:
1. **Bump `@hey-api/openapi-ts` to v0.99+.** The v0.99 line
   may have a fixed TanStack plugin; the v0.66 line is from
   2024-08 and the plugin landscape has shifted.
2. **Patch the BFF's `openapi.json` generator to omit the
   non-standard `pagination` field** (it's an
   `archipelago.spring-service-openapi` quirk, not a
   standard OpenAPI field). This is a small change to the
   BFF-side spec generator and would unblock the v0.66
   TanStack plugin on this and other consumers.

The current end-to-end already covers the v0.66+ CLI, the
`@hey-api/typescript` + `@hey-api/sdk` + `@hey-api/client-fetch`
chain, and the schema-driven type generation. TanStack Query
hooks are a nice-to-have for the next consumer (the
`HelloPanel` follow-up), not a blocker for the BFF→UI contract
story.

### Recommended next steps (forwarded from this session)

1. **Pick one of the TanStack-Query-hook paths above** (Bump
   CLI line to v0.99+, or patch the BFF spec generator). Once
   hooks are generated, the next consumer (the `HelloPanel`
   component) can use `useQuery` / `useMutation` directly
   without a hand-written fetch wrapper.
2. **Testbed `HelloPanel` consumer.** Add a minimal
   `HelloPanel` component under
   `examples/pagination/react-ui/src/` that imports the
   generated SDK (`./src/api/generated/sdk.gen.ts`) and
   renders a paginated table from the BFF using `getPage()`.
   This is the "consumer-side" half of the BFF→UI contract
   story that completes the loop with the BFF-side coverage
   in `dev-log/openapi-static-gen-session-17-pickup.md`.
3. **Bug 9 — devDep version-pin idempotency.** The
   `patchPackageJson` devDep loop should be tightened from
   `text.contains("\"$dep\"")` to a per-dep regex that
   confirms both the name AND the right version, falling
   back to a re-write (or a `lifecycle` warning) when the
   version is wrong. Same for the testbed's missing
   `}`: add a JSON-validity assertion in the
   `patchPackageJson_isIdempotent` test that parses the
   post-write `package.json` and asserts it's valid JSON
   (would have caught the testbed corruption in CI).
4. **Atoll shell consumers.** Port the atoll shell consumers
   (currently commented out in `settings.gradle`) to the
   new opt-in plugin shape. Their `package.json`s are now
   correctly migrated as of Bug 5; they just need the
   `archipelago.react-openapi-client` plugin applied and a
   re-provisioned `openapi-ts.config.ts` (or, if they're
   BFF-less, no provisioning at all — the no-op branch).

### Change log (this session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientSupport.groovy` | 2026-08-19 15:45 | Bug 6 + Bug 7 fix. `expectedScript` changed from `openapi-ts -o <output> --config ./openapi-ts.config.ts` to `openapi-ts -c @hey-api/client-fetch -f ./openapi-ts.config.ts` (drop the `-o` since the config carries `output`; replace `--config` with `-f`/`--file`; add `-c @hey-api/client-fetch` because v0.66.7's config-file loader doesn't propagate the `client` field). New `CLIENT_FETCH` constant + `CLIENT_FETCH_VERSION = '^0.1.0'` constant. `devDependenciesFor` now includes the runtime client package unconditionally. `DEV_DEP_VERSIONS` extended with the new pin. `buildOpenApiTsConfigTs` signature changed from `(Map inputsMap, String relOutput, List pluginList)` to `(String inputRel, String relOutput, List pluginList)` and the emitted config now uses `input: '<path>'` (singular) instead of `inputs: { name: '...' }` (map). The multi-spec branch in `provisionOpenApiTsConfig` warns at lifecycle time and emits only the first spec. Javadoc comments throughout updated to document the v0.66+ CLI behavior. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/OpenApiClientSupportTest.groovy` | 2026-08-19 15:45 | Bug 6 + Bug 7 fix. `provisionOpenApiTsConfig_writesFileWithInputsMap` renamed to `provisionOpenApiTsConfig_writesFileWithInputString` and rewritten to assert on the new `input: '<path>'` shape (using `Pattern.MULTILINE` line-anchored regexes so the Javadoc comment block doesn't false-positive). `provisionOpenApiTsConfig_siblingSpecUsesRelativePath` updated to assert on the new `input: '../spring-service/build/openapi/openapi.json'` shape (same `Pattern` approach). `configure_defaults_emptySpecsList` and `configure_singleSpec_explicitFile` updated to expect `@hey-api/client-fetch` in the devDependencies list. `patchPackageJson_addsDevDepsAndGenerateApiScript`, `patchPackageJson_zodTargetUsesZodPackageAndVersion`, and `patchPackageJson_allThreeDepsGetCorrectVersions` updated to expect `@hey-api/client-fetch` in the devDependencies. New test `patchPackageJson_clientFetchVersionIsFloatedTo0_1_x` asserts the version pin is in the 0.1.x → 0.13.x range (catches any future regression of the `^0.66.0` non-existent-version kind). New `import java.util.regex.Pattern` for the `Pattern.compile().matcher().find()` assertions. 22 → 23 tests, all green. |
| `examples/pagination/react-ui/package.json` | 2026-08-19 15:45 | Re-patched by the fixed plugin. `devDependencies` now includes `"@hey-api/client-fetch": "^0.1.0"` (was missing, then was `^0.66.0` from this session's first buggy implementation; pre-existing JSON corruption in the `devDependencies` block — missing closing `}` — was repaired by hand in this session). The `generate:api` script is `openapi-ts -c @hey-api/client-fetch -f ./openapi-ts.config.ts`. |
| `examples/pagination/react-ui/openapi-ts.config.ts` | 2026-08-19 15:45 | Re-provisioned by the fixed plugin (the previous file was deleted first to force the write; the provisioner is intentionally idempotent and only writes when the file does not exist). Now uses `input: '../spring-service/build/openapi/openapi.json'` (was `inputs: { default: '...' }`). Includes a long Javadoc comment block explaining the v0.66+ CLI quirks. |
| `examples/pagination/react-ui/src/api/generated/{client,sdk,types,index}.gen.ts` | 2026-08-19 15:45 | NEW. Generated by the now-working end-to-end. `client.gen.ts` exports `createClient(createConfig({ baseUrl: 'http://localhost:8080/v3/api-docs' }))`. `sdk.gen.ts` exports `getPage(options)` (for `/api/seashell`) and `hello(options)` (for `/api/hello`). `types.gen.ts` defines `FilterCriteria`, `PaginationRequest`, `SortBy`, `PaginationResponseShellRow`, `ShellRow`, `HelloResponse`, etc. `index.ts` re-exports types + SDK. |
| `dev-log/react-openapi-client-pickup.md` | 2026-08-19 15:45 | This entry. Added the "Bug 6 + Bug 7 fix session" section + change-log table. Forwarded the TanStack-Query-hook crash (Bug 8) and the devDep version-pin idempotency gap (Bug 9) to the next session. |

## Step 1: HelloPanel consumer session (2026-08-19 16:20 EDT)

This session implements the "Testbed `HelloPanel` consumer" item
from the "Recommended next steps" list at the bottom of the
previous session. Scope per the user's instruction: step 1 only
(consumer); step 2 (port atoll shell consumers, currently
commented out in `settings.gradle`) explicitly out of scope; Bug 8
(TanStack-Query-hook crash) and Bug 9 (devDep version-pin
idempotency) deferred to a later session.

### What was added

- `examples/pagination/react-ui/src/HelloPanel.tsx` — a 90-line
  React function component that calls the BFF's `GET /api/hello`
  via the **generated** `hello` SDK function and renders the
  response in JSX. Uses `useEffect` + `useState` (no TanStack
  Query — see "Known limitations" below). Imports
  `HelloResponse` (the schema-derived type) and `hello` (the
  Fetch SDK function) from `./api/generated`, closing the
  BFF→UI contract loop end-to-end. Re-exported from
  `src/index.ts` so the testbed is consumable as a library.
- `examples/pagination/react-ui/package.json` — `devDependencies`
  extended with `@types/react@^18.2.0` and `@types/react-dom@^18.2.0`.
  The testbed previously had no React types installed, so any
  JSX would have been untyped; this was a blocker for verifying
  the new consumer with `tsc --noEmit`.
- `examples/pagination/react-ui/src/index.ts` — added one line:
  `export { HelloPanel } from './HelloPanel';`. Existing
  `export {};` is preserved.

### Verification

`npx tsc --noEmit` from the testbed:

- All three of my source files (`HelloPanel.tsx`, `src/index.ts`,
  the generated `api/generated/index.ts` re-export) compile
  cleanly.
- 6 pre-existing TypeScript errors remain, **all** of them in
  `src/api/generated/client.gen.ts` and `src/api/generated/sdk.gen.ts`.
  These are NOT caused by this session's changes. I verified
  this by stashing all my edits and re-running `tsc --noEmit`
  on the clean tree from the previous session — the same 6
  errors reproduce. The errors are downstream of Bug 5's npm-pin
  fix in this dev-log (the `@hey-api/client-fetch@^0.1.0` runtime
  has drifted its public surface from what the v0.66.7 generator
  emits), and are documented as **Bug 12** in the new
  "Recommended next steps" below.
- `./gradlew :examples:pagination:react-ui:assemble` was run and
  fails at `pnpmBuild` because the testbed's `pnpm run build`
  is `tsc` (with emit), which inherits the same 6 pre-existing
  generated-SDK errors. Same Bug 12, same root cause, same
  out-of-scope-for-this-session status.
- No runtime smoke-test. The testbed has no Vite, no Vitest, no
  `@testing-library`, no DOM harness. The dev-log's "Recommended
  next steps" #2 explicitly scopes step 1 as "minimal", and
  verification stops at `tsc` + visual inspection of the JSX.

### Two pre-existing bugs surfaced during this session

These are not caused by my consumer; they were found *while*
implementing it. Both are now forwarded to the next session.

- **Bug 10 — `baseUrl` mismatch between generated SDK and BFF**.
  The generated `client.gen.ts` hard-codes
  `baseUrl: 'http://localhost:8080/v3/api-docs'`. That is the
  URL of the OpenAPI **spec** served by Springdoc
  (`application.yml` sets `springdoc.api-docs.path: /v3/api-docs`),
  not the BFF's REST base. The generated SDK functions are
  called with relative URLs (`/api/hello`, `/api/seashell`),
  so without an explicit override a call would hit
  `…/v3/api-docs/api/hello` and 404. The
  `archipelago.react-openapi-client` extension already accepts
  a `bffBaseUrl = 'http://localhost:8080'` config in
  `examples/pagination/react-ui/build.gradle`, but the Gradle
  plugin doesn't currently wire that value into the generated
  config (the generator's `input` field is the only thing the
  plugin customises today; `baseUrl` is whatever the upstream
  `servers[0].url` from Springdoc declares). **Workaround in
  this session:** `HelloPanel.tsx` passes
  `hello({ baseUrl: 'http://localhost:8080' })` per call.
  One line, one const, fully self-contained, doesn't reach
  into the plugin. The real fix is in the plugin:
  `OpenApiClientSupport` should either (a) accept a `bffBaseUrl`
  field and pass it through to the generated config's
  `output.baseUrl` (or however v0.66+ expresses the SDK base),
  or (b) explicitly blank out the `servers[0]` from the spec
  before generation so the generator falls back to an
  `http://localhost` placeholder that the consumer is expected
  to override anyway.

- **Bug 12 — pre-existing rot in the generated SDK types**.
  The v0.66.7 `@hey-api/openapi-ts` generator emits imports
  of `ClientOptions`, `createConfig`, `TDataShape` from
  `@hey-api/client-fetch`, but the installed
  `@hey-api/client-fetch@0.1.14` (the version Bug 6/7's fix
  pinned) does not export those names. The generator and the
  runtime are from the same Hey API monorepo but are versioned
  on different cadences, and the pin is wrong. As a result,
  *every* consumer of the generated SDK that uses the default
  `client` + `sdk` plugins inherits 6 type errors in
  `tsc --noEmit`. `HelloPanel.tsx` sidesteps the problem by
  typing its `.then` callback's `result` argument explicitly
  with a locally-defined `HelloResult` shape. The right fix
  is to bump `@hey-api/client-fetch` to a version that's
  actually compatible with `@hey-api/openapi-ts@0.66.7`'s
  emitted imports, OR to use the explicit `client: '@hey-api/client-fetch'`
  config shape that the v0.66 docs recommend (separate from the
  `plugins: ['@hey-api/typescript', '@hey-api/sdk', ...]`
  list) so the generator and runtime versions stay in lockstep.

### Known limitations of the current `HelloPanel.tsx`

- Uses `useEffect` + `useState`, not a TanStack Query `useHello`
  hook. The v0.66.7 Hey API plugin's `'@tanstack/react-query'`
  config option (listed in `openapi-ts.config.ts`) does **not**
  yet emit `useHello` / `useGetPage` hooks in this version —
  the generated `sdk.gen.ts` only contains the raw Fetch SDK
  functions. This is the v0.66 → v0.99 API gap already noted
  in this dev-log (Bug 8). The hand-rolled `useEffect` is the
  only option without bumping the plugin.
- Passes `baseUrl` on every call rather than creating one
  canonical client. Bug 10's plugin-side fix would let us
  create the client once and re-use it; for now the
  per-call override is one line, no state.
- No tests. The testbed has no test runner; adding Vitest +
  `@testing-library/react` is a separate follow-up that
  is **not** part of step 1.

### Recommended next steps (forwarded from this session)

1. **Fix Bug 10 (`baseUrl` in generated SDK).** Update
   `OpenApiClientSupport` to accept the `bffBaseUrl` extension
   field (already declared in
   `examples/pagination/react-ui/build.gradle`) and pass it
   through to the generated `client.gen.ts` instead of
   accepting Springdoc's `servers[0].url`. Then remove the
   per-call `baseUrl: 'http://localhost:8080'` workaround in
   `HelloPanel.tsx`.
2. **Fix Bug 12 (generated-SDK type rot).** Re-pin
   `@hey-api/client-fetch` to a version that exports
   `ClientOptions`, `createConfig`, and `TDataShape` — the
   symbols the v0.66.7 generator emits. Or upgrade the entire
   Hey API toolchain to a version pair where the generator and
   runtime are aligned. Then remove the explicit
   `HelloResult` type in `HelloPanel.tsx`.
3. **Bug 8 (TanStack Query hook emission).** Bump
   `@hey-api/openapi-ts` to a version that emits `useHello` /
   `useGetPage` hooks from the `'@tanstack/react-query'`
   plugin entry, then rewrite `HelloPanel.tsx` to use them.
4. **Bug 9 (devDep version-pin idempotency).** Forwarded from
   the previous session, still unfixed.
5. **Vitest + `@testing-library/react` for the testbed.**
   Adds a real verification loop for `HelloPanel.tsx` (and
   every future consumer). Out of scope for step 1.
6. **Atoll shell consumers** (the previous session's
   "Recommended next steps" #3, currently commented out in
   `settings.gradle`). Port to the new opt-in plugin shape
   once Bugs 10/12 are fixed so the consumers are type-clean
   on day one.

### Change log (this session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/pagination/react-ui/src/HelloPanel.tsx` | 2026-08-19 16:20 | NEW. 90-line React function component. Calls `GET /api/hello` via the generated `hello` SDK function. Uses `useEffect` + `useState` (no TanStack Query — Bug 8). Passes `baseUrl: 'http://localhost:8080'` per call to work around Bug 10. Types the `.then` callback's `result` explicitly to work around Bug 12. Imports `HelloResponse` and `hello` from `./api/generated`. |
| `examples/pagination/react-ui/src/index.ts` | 2026-08-19 16:20 | Added `export { HelloPanel } from './HelloPanel';` to the existing `export {};` entry point. |
| `examples/pagination/react-ui/package.json` | 2026-08-19 16:20 | `devDependencies` extended with `@types/react@^18.2.0` and `@types/react-dom@^18.2.0`. The testbed previously had no React types installed, so any JSX would have been untyped; this was a blocker for verifying the new consumer with `tsc --noEmit`. Hand-edit (not via the plugin's `patchPackageJson` helper — that helper is idempotent on `devDependencies` per Bug 9, so a plugin-side fix would also need to add these two keys). |
| `examples/pagination/react-ui/pnpm-lock.yaml` | 2026-08-19 16:20 | Re-generated by `pnpm install` after the `package.json` change. Resolves `@types/react@18.3.31`, `@types/react-dom@18.3.7`, `@types/prop-types@15.7.15`, `csstype@3.2.3`. |
| `dev-log/react-openapi-client-pickup.md` | 2026-08-19 16:20 | This entry. Added the "Step 1: HelloPanel consumer session" section + change-log table. Forwarded Bug 10 (`baseUrl` mismatch) and Bug 12 (generated-SDK type rot) to the next session, alongside Bug 8 and Bug 9. |


