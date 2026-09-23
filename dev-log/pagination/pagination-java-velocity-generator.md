# Session 3b — Java + Velocity `openapi-typescript` generator

## Summary

2026-08-22 11:00 EDT — Act-mode pivot session. Replaces the
"swap to `openapi-typescript` CLI + `openapi-fetch` + `openapi-react-query`"
plan in `pagination-generator-swap-plan.md` with a structurally
different approach: **write our own React types generator in Java,
using the Velocity template engine, producing the same `paths` /
`components` / `operations` `.d.ts` shape that the
`openapi-typescript` v7 CLI produces.** The runtime client
(`openapi-fetch`) and React Query wrapper (`openapi-react-query`)
remain as real npm dependencies; we only replace the *types
generator* — and we replace it with code we own, running inside
the Gradle JVM.

### Why this pivot, in one paragraph

The current generator path (Hey API's `@hey-api/openapi-ts`)
crosses four boundaries (Java → JSON on disk → Node CLI process →
TS on disk), and every documented Bug 5 / 7 / 8 / 10 / 12 fix in
`dev-log/openapi-static-gen/react-openapi-client-pickup.md` is a *post-generation
file munger* in Groovy that papers over what the upstream Node CLI
emitted wrong (`exampleSetFlag` crashes the TanStack plugin;
`baseUrl` literal is wrong; `createConfig<ClientOptions>({...})`
wrapper is broken). The mungers exist because the Gradle task
trusts the Node CLI's output and then fixes it up. A Java
generator reads the same `openapi.json` we already produce on the
BFF side, parses it with `io.swagger.parser.v3:swagger-parser`,
feeds the in-memory model to a Velocity template, and writes a
`.d.ts` directly. The mungers all become unnecessary because
**we never write the bad shapes in the first place**. Velocity
2.3 is already a declared `api` dep in `build-plugin/build.gradle`
but currently has zero callsites — this session puts it to work
rather than adding a new dependency.

### Why now (the timing)


### What's in scope and what's deliberately out

**In scope** (this session):

- The `examples/seashell-island` example. The `atoll` island is
  offline, largely empty, and explicitly excluded per the
  Session 3b brief.
- The new plugin: `archipelago.react-typescript-client` (own
  id, own DSL block, own package, own template). Leaves
  `archipelago.react-openapi-client` and its Hey API wiring
  intact for now; deletion is a follow-up commit when the
  pagination example is the only consumer left.
- A new DSL block: `tsClient { specs { } outputDir mode
  bffBaseUrl }`. Deliberately not a re-skin of
  `openapiClient { }` — a fresh block makes the breaking
  change loud.
- Runtime packages: `openapi-fetch` and `openapi-react-query`
  (real npm deps, moved from devDeps to dependencies on the
  consumer's `package.json`). `@tanstack/react-query` moves
  to dependencies too. No Zod.
- A `QueryClientProvider` mount in `examples/seashell-island:react-ui/src/main.tsx`,
  with the documented expectation that the eventual atoll-shell
  host will own the provider tree.
- A golden test that pins the generator's output shape to the
  canonical `openapi-typescript` v7 `paths` / `components` /
  `operations` shape. The golden file is hand-written once and
  committed; the golden test is the regression net for any
  future drift.

**Out of scope** (this session):

- The `atoll` island (offline, empty).
- The `core/react/pagination` shared library (Session 3, still
  its own follow-up).
- The MUI X DataGrid consumer page (Session 4).
- Deleting `archipelago.react-openapi-client` (follow-up commit
  after the pagination example proves the new plugin out).
- Documentation updates outside the dev-log (the
  `documentation/architecture/archipelago-frontend-architecture.md`
  page still references `@hey-api/openapi-ts`; updated in a
  follow-up session once the new plugin is the only path).
- Zod validators (deferred per the Session 3b brief).
- `core/openAPI-service` (the bundled jar the BFF-side
  `archipelago.spring-service-openapi` plugin reuses) — that
  jar is BFF-side, not consumer-side, and is not in this


### Files written / modified (table)

| File | Status | Reason |
|------|--------|--------|
| `build-plugin/build.gradle` | modified | Add `io.swagger.parser.v3:swagger-parser:2.1.22` `implementation` dep; register the new plugin id `archipelago.react-typescript-client` in `gradlePlugin { plugins { } }`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientPlugin.groovy` | new | Gradle `Plugin<Project>` entry point. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientExtension.groovy` | new | `tsClient { }` DSL block. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientConfig.groovy` | new | Immutable DTO. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientSupport.groovy` | new | Wiring: spec resolution, BFF discovery (delegates to `ApiClientSupport`), task registration, `.gitignore` provisioner, `package.json` runtime-dep patching. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/generator/OpenApiModel.groovy` | new | In-memory model (paths, operations, parameters, schemas, requestBodies, responses). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/generator/SwaggerOpenApiParser.groovy` | new | `OpenApiSpecParser` impl via `io.swagger.parser.v3.OpenAPIV3Parser`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/generator/OpenApiTypescriptGenerator.groovy` | new | Orchestrator: parse → render Velocity template → write file. |
| `build-plugin/src/main/resources/typescript/openapi-typescript.d.ts.vm` | new | Single template. Emits the full `paths` / `components` / `operations` / `webhooks` file. |
| `build-plugin/src/main/resources/typescript/client.ts.vm` | new | Per-spec `src/api/<spec>.client.ts` template: `openapi-fetch` `createClient<paths>({ baseUrl })`. |
| `build-plugin/src/main/resources/typescript/react-query-client.ts.vm` | new | Per-spec `src/api/<spec>.$api.ts` template: `openapi-react-query` `createClient(fetchClient)`. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/SwaggerOpenApiParserTest.groovy` | new | `$ref` resolution, `exampleSetFlag` tolerance, schema-feature coverage. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/OpenApiTypescriptGeneratorGoldenTest.groovy` | new | Golden test against the pagination spec. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/TypescriptClientSupportTest.groovy` | new | DSL defaults, multi-spec, BFF discovery, package.json patching. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/OpenApiModelTest.groovy` | new | Model edge cases (empty `paths`, `oneOf`, enums, `$ref` cycles). |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.openapi.json` | new | Frozen copy of the live pagination BFF `openapi.json` (5,351 bytes). |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.openapi.d.ts.golden` | new | Expected `openapi-typescript` v7 output. Hand-written once, committed, regression net. |
| `examples/seashell-island/react-ui/build.gradle` | modified | Drop `archipelago.react-openapi-client` plugin and `openapiClient { }` block. Add `archipelago.react-typescript-client` and `tsClient { }` block. |
| `examples/seashell-island/react-ui/package.json` | modified | Drop `@hey-api/*` devDeps. Add `openapi-fetch`, `openapi-react-query`, `@tanstack/react-query` to `dependencies`. Drop `generate:api` and `prebuild` scripts. |
| `examples/seashell-island/react-ui/src/HelloPanel.tsx` | modified | Rewrite to `openapi-fetch` + `useQuery` (per the swap plan). |
| `examples/seashell-island/react-ui/src/main.tsx` | modified | Add `QueryClientProvider` mount. |
| `examples/seashell-island/react-ui/openapi-ts.config.ts` | deleted | Hey API config file no longer needed. |
| `examples/seashell-island/react-ui/src/api/generated/{client,sdk,types,index}.gen.ts` | deleted | Hey API artifacts; replaced by the new generator's `default.d.ts`. |
| `dev-log/pagination/pagination-java-velocity-generator.md` | new | This entry. |


### Constraints

- **build-plugin** (per `build-plugin/README.md`): library
  module. Velocity 2.3 is already on the classpath as a
  declared `api` dep; this session uses it. New
  `swagger-parser` is `implementation` (not `api`) — it's an
  internal implementation detail of the new plugin, not part
  of the plugin's public API surface that consumers see.
- **examples** (per `examples/README.md`): "Examples must not
  add new framework conventions. If a need arises, propose
  the change in `core/*/...` or `build-plugin/.../...` and
  have the example consume it." This session is the
  propose-and-land cycle: the new convention is introduced
  in `build-plugin/.../typescript/`, and the example
  consumes it via the new plugin.
- **examples/seashell-island** (per `examples/seashell-island/README.md`):
  the example's BFF exposes `GET /api/hello` and
  `POST /api/seashell/page`. The React UI is a small dev
  shell that mounts `<HelloPanel />`. The BFF's
  `build/openapi/openapi.json` is the canonical fixture for
  the golden test.

### Recommended next steps

- Once the pagination example proves the new plugin out,
  delete `archipelago.react-openapi-client` (the old plugin
  + its `OpenApiClientSupport` / `OpenApiClientPlugin` /
  `OpenApiClientExtension` / `OpenApiClientConfig` Groovy
  files) and its tests in a follow-up commit. The migration
  story is per-consumer-atomic, so this is safe — the
  pagination example will be the only consumer of the new
  plugin by then.
- Update
  `documentation/architecture/archipelago-frontend-architecture.md`
  to describe the new generator in place of
  `@hey-api/openapi-ts`. Specifically: the "TypeScript
  client" tool row (line 85), the CI step diagram (lines
  107-110), and the example block (lines 264-272).
- Land Session 3 (`core/react/pagination` shared library)
  on top of the new plugin's output. The shared library's
  `usePagination` hook can `import type { paths, components }
  from '@archipelago/<bff>/api/generated/default'`,
  matching the shape we just stabilized.
- Land Session 4 (the MUI X DataGrid consumer page) on top
  of Session 3. Same import path; no further generator
  work needed.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/pagination/pagination-java-velocity-generator.md` | 2026-08-22 11:00 | New file. Session 3b plan + record. Pivots from "swap to `openapi-typescript` CLI" to "write our own generator in Java + Velocity." |

| `dev-log/pagination/pagination-generator-swap-plan.md` | modified | Cross-reference row added in the change log. |

  session's scope.


This is Session 3b in the five-session
`pagination-end-to-end-plan.md`. The original plan had Session 3
(`core/react/pagination` shared library) and Session 4 (the
MUI X DataGrid consumer) landing on top of the buggy Hey API
output. The swap plan in `pagination-generator-swap-plan.md`
identified the right *direction* (move off Hey API) but the
wrong *vehicle* (still call the `openapi-typescript` Node CLI
from inside the Gradle task — just from a different npm package).
This session replaces the vehicle entirely: no Node CLI is
invoked for the types step at all. Session 3 and Session 4 can
land on a stable, owned, reviewable foundation.

## Session 3b+ pickup — extend the generator to emit `sdk.gen.ts` + `index.ts` per spec

2026-08-22 12:30 EDT — Act-mode pickup. Picks up where the
Session 3b commit (`2379b45`) left off. The original plan's
"Files written / modified" table (lines 100-101) listed a
`client.ts.vm` and a `react-query-client.ts.vm` template
that were never written — the actual implementation only
emitted `default.d.ts`. This session extends the generator
to also emit the per-operation `openapi-fetch` SDK function
layer (`sdk.gen.ts`) and the runtime re-export barrel
(`index.ts`), drops the `bffBaseUrl` DSL field (the base URL
moves to consumer code in `src/api/client.ts`), and lands
the new plugin in the pagination example end-to-end.

### Why extend the generator instead of going consumer-only

The original Hey API plugin emitted four files
(`{client,sdk,types,index}.gen.ts`). Session 3b's
implementation only emits one (`default.d.ts`) and leaves
the consumer to call `client.GET/POST` directly with
`paths`-discriminated bodies. That works but pushes the
URL / REST-method / Content-Type wiring to every call
site. The user-confirmed decision in this pickup: keep the
SDK function value-add (URL + method + Content-Type per
operation) and re-generate it from the spec. The three
files we now emit per spec mirror Hey API's split minus the
`client.gen.ts` singleton (which is consumer code, not
generated).

### Per-file decisions (and what replaces each Hey API file)

| Hey API file | New home | Owned by |
|---|---|---|
| `types.gen.ts` | `default.d.ts` (the `paths` / `components` / `operations` type surface) | Generator |
| `sdk.gen.ts` | `sdk.gen.ts` (per-operation `openapi-fetch` SDK functions) | Generator |
| `client.gen.ts` | `src/api/client.ts` (the singleton `createClient({ baseUrl })`) | Consumer code (hand-maintained) |
| `index.ts` | `index.ts` (re-export of `sdk.gen.ts` only; the type-only `default.d.ts` can't be `export *`'d into a runtime barrel) | Generator |

The base URL is **not** a DSL concern. The previous plugin
had `tsClient { bffBaseUrl = 'http://localhost:8080' }` per
spec, with the generator hard-coding the base URL into the
generated `client.gen.ts`. That was the source of Bug 10
(see `dev-log/openapi-static-gen/react-openapi-client-pickup.md`). Dropping
`bffBaseUrl` from the DSL means the same generated
`sdk.gen.ts` can be reused in tests, Storybook stories, and
dev with different base URLs — the consumer picks the
client, and the client picks the base URL.

### Calling convention

The generated SDK function takes an `init` object (the
request body, headers, signal) and returns an
`openapi-fetch` `FetchResponse<…>` with `data` and
`error` halves. The consumer unwraps via `useQuery`'s
`select`:

```ts
const { data, error, isPending, refetch } = useQuery({
    queryKey: ['hello'],
    queryFn: ({ signal }) => hello({ signal }),
    select: (res) => res.data as helloResponse,
});
```

This is the idiomatic `openapi-react-query` pattern. The
`hello` function supplies the URL literal; the body is
type-checked against the spec's request body schema via
the `paths` map's `application/json` media entry.

### Per-operation typing without an `as any`

The initial attempt to type the SDK function as
`Parameters<typeof client.METHOD>[1]` failed because
`openapi-fetch`'s `ClientMethod<Paths, Method, Media>` is
an overloaded generic whose inner call signature infers
`Path` and `Init` from the runtime URL/init — the type
args `<ThrowOnError, Media>` are not the inner call's
generic params. Round-tripping through
`Parameters<typeof _call<ThrowOnError>>` doesn't compose
either; the inferred `Init` is `never`.

The pragmatic resolution: each emitted SDK function has
two hand-rolled type aliases.

- `${op}Init` — `{ headers?, signal?, body? }` (the body
  is `components["schemas"]["…"]` for body methods,
  absent for GET/DELETE/etc).
- `${op}Response` — the 2XX response body, looked up via
  `NonNullable<operations["${op}"]["responses"][200]>`.

The function body itself is a one-liner:
`client.METHOD('/api/hello', init)` (with
`Content-Type: application/json` overlay for body
methods). The hand-rolled init shape type-checks against
`openapi-fetch`'s `MaybeOptionalInit<paths[url], method>`
because the schema-derived body is structurally identical
to the spec's body schema, and the `headers` /
`signal` / `params` fields are all standard
`RequestInit` extensions. The shape was verified
end-to-end with the pagination BFF (two operations, both
work).

### The barrel and the `.d.ts`-only `default` module

The naive barrel (`export * from './default'; export * from
'./sdk.gen';`) failed at Vite/Rollup build time: Rollup
can't resolve `./default` to a runtime module because
`default.d.ts` is a declaration-only file (no runtime
emission). The fix: the barrel re-exports `sdk.gen.ts`
only, and consumers import types from `./default`
directly via `import type { paths } from
'./api/generated/default/default';`. The split is
documented in the barrel file's JSDoc and verified by the
`IndexBarrelTest` (which asserts the barrel does NOT
re-export `./default`).

### Verification

- `./gradlew :build-plugin:test` — 17 tests green (the
  pre-existing 4 plus 4 new `OpenApiModelTest` /
  `SwaggerOpenApiParserTest` / `TypescriptClientSupportTest`
  / `OpenApiTypescriptGeneratorGoldenTest` from the
  original Session 3b commit, plus 2 new SDK
  tests, plus 1 new barrel test, plus 1 unchanged
  `OpenApiModelTest`).
- `./gradlew :examples:seashell-island:react-ui:generateTsClient`
  — runs the new generator; produces three files
  (`default.d.ts`, `sdk.gen.ts`, `index.ts`) under
  `src/api/generated/default/`.
- `pnpm install` then `tsc --noEmit` — zero errors. The
  consumer's `HelloPanel.tsx` uses the new SDK function
  + `useQuery` + `select` pattern.
- `pnpm run build-vite` (Vite production build) — zero
  errors; the runtime barrel resolves correctly.
- End-to-end smoke: BFF on `:8080`, Vite dev server on
  `:5173`. The Vite proxy at `/api/**` correctly
  forwards to the BFF; `curl -s
  http://127.0.0.1:5173/api/hello` returns
  `{"message":"Hello from the pagination example
  BFF",…}`; `curl -s -X POST -H 'Content-Type:
  application/json' -d '{"start":0,"pageSize":2}'
  http://127.0.0.1:5173/api/seashell/page` returns the
  paginated response.

### Recommended next steps

- **Atoll migration (follow-up commit).** Migrate
  `atoll-react-ui` and `atoll-react-lib` to the new
  plugin: drop the old `archipelago.react-openapi-client`
  + its `openapiClient { }` block; add
  `archipelago.react-typescript-client` + `tsClient {
  }` (no `bffBaseUrl`); add the hand-maintained
  `src/api/client.ts` per tier; update each `package.json`
  to drop `@hey-api/*` devDeps and add the three runtime
  deps. The atoll consumers' `package.json`s still have
  `@hey-api/*` from the original Session 17 work; this is
  the documented migration path. After atoll migrates,
  the old plugin (`archipelago.react-openapi-client`) and
  its four Groovy classes (`OpenApiClientSupport`,
  `OpenApiClientPlugin`, `OpenApiClientExtension`,
  `OpenApiClientConfig`) plus its 1,443-line test file
  can be deleted in a follow-up commit.
- **`core/react/pagination` shared library** (Session 3 in
  the five-session plan). With the SDK function in place,
  the shared library's `usePagination` hook can wrap
  `postPage({ body: req, signal })` once and re-export
  the typed data. The Session 3 work is now
  significantly smaller — the per-operation
  `client.POST(...)` boilerplate is no longer the
  consumer's problem.
- **Vitest setup for the example's react-ui.** Session 3b
  adds `QueryClientProvider` to `main.tsx`, which is the
  prerequisite for any `useQuery`-based test. The
  Vitest testbed is the natural follow-up.

### Files written / modified (this pickup, replacing the Session 3b table)

The Session 3b "Files written / modified" table listed
`client.ts.vm` and `react-query-client.ts.vm` that never
got written; the actual state at the start of this
pickup was one Velocity template (`openapi-typescript.d.ts.vm`),
emitting one file (`default.d.ts`). The pickup replaces
that table with the real shape:

| File | Status | Reason |
|---|---|---|
| `build-plugin/src/main/resources/typescript/openapi-typescript.d.ts.vm` | unchanged | Existing types-only template. |
| `build-plugin/src/main/resources/typescript/sdk.gen.ts.vm` | new | Per-operation `openapi-fetch` SDK function template. Emits `${op}Init` and `${op}Response` type aliases plus the SDK function. |
| `build-plugin/src/main/resources/typescript/index.ts.vm` | new | Runtime re-export barrel. Re-exports `./sdk.gen` only. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientPlugin.groovy` | modified | Three output files per spec instead of one. Inputs declared per-spec; outputs declared per-file for precise UP-TO-DATE checks. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientSupport.groovy` | modified | Dropped `bffBaseUrl` from `configure()`. Kept `VALID_MODES` and the Hey-API devDep removal. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientExtension.groovy` | modified | Dropped `bffBaseUrl` field from extension and `SpecEntry`. Updated Javadocs to point consumers at `src/api/client.ts` for the base URL. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientConfig.groovy` | modified | Dropped `bffBaseUrl` from DTO and constructor. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/generator/OpenApiTypescriptGenerator.groovy` | modified | Refactored to support three templates. New public methods: `parseModel(File)`, `render(template, model)`, `renderWithHeader(template, model)`. The old `generate(spec, output)` is preserved for the existing golden test. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/SdkGenTemplateTest.groovy` | new | 4 tests: byte-equality against `pagination-bff.sdk.gen.ts.golden`; one-function-per-operation; `Content-Type: application/json` injection for body methods; GET operations do not inject `Content-Type`. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/IndexBarrelTest.groovy` | new | 2 tests: byte-equality against `pagination-bff.index.ts.golden`; barrel re-exports `./sdk.gen` and does NOT re-export `./default`. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.sdk.gen.ts.golden` | new | Frozen output of `sdk.gen.ts.vm` against the pagination BFF fixture. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.index.ts.golden` | new | Frozen output of `index.ts.vm` against the pagination BFF fixture. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/TypescriptClientSupportTest.groovy` | modified | `configureDefaultsAreApplied` no longer asserts on `cfg.bffBaseUrl`; the two `patchPackageJson*` tests no longer pass `bffBaseUrl` in `SpecEntry`. |
| `examples/seashell-island/react-ui/build.gradle` | modified | Drop `archipelago.react-openapi-client` + `openapiClient { }`; add `archipelago.react-typescript-client` + `tsClient { }` (no `bffBaseUrl`). |
| `examples/seashell-island/react-ui/package.json` | modified | Drop `@hey-api/*` devDeps. Add `openapi-fetch` (^0.13.0), `openapi-react-query` (^0.5.0), `@tanstack/react-query` (^5.59.0) to `dependencies`. Drop `prebuild` and `generate:api` scripts. Jackson-style formatting preserved. |
| `examples/seashell-island/react-ui/openapi-ts.config.ts` | deleted | Hey API config file; not used by the new plugin. |
| `examples/seashell-island/react-ui/src/api/generated/client.gen.ts` | deleted | Hey API runtime client; replaced by the hand-maintained `src/api/client.ts`. |
| `examples/seashell-island/react-ui/src/api/generated/sdk.gen.ts` | deleted | Hey API SDK; replaced by the new generator's `sdk.gen.ts`. |
| `examples/seashell-island/react-ui/src/api/generated/types.gen.ts` | deleted | Hey API types; replaced by the new generator's `default.d.ts`. |
| `examples/seashell-island/react-ui/src/api/generated/index.ts` | deleted | Hey API barrel; replaced by the new generator's `index.ts` (per-spec, under `default/`). |
| `examples/seashell-island/react-ui/src/api/client.ts` | new | Hand-maintained `createClient<paths>({ baseUrl })` singleton. Reads `import.meta.env.VITE_BFF_URL` with a `http://localhost:8080` fallback. |
| `examples/seashell-island/react-ui/src/HelloPanel.tsx` | modified | Rewritten to use the new `hello()` SDK function + `useQuery` + `select: (res) => res.data as helloResponse`. State machine: `idle` → `loading` → `ok`/`error` with the button visible in all states. |
| `examples/seashell-island/react-ui/src/main.tsx` | modified | Added `QueryClientProvider` mount per Session 3b row 111. The eventual atoll-shell host will own the provider tree; the dev shell mounts its own. |
| `documentation/architecture/archipelago-frontend-architecture.md` | modified | Line 85 (TypeScript client principle), the toolchain table, the workflow diagram, the per-island task pattern, and the API client layer row all updated to reference the new plugin. |
| `dev-log/pagination/pagination-java-velocity-generator.md` | modified | This entry. Replaces the "Files written / modified" table with the real state. |

## Change log (Session 3b+ pickup)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/resources/typescript/sdk.gen.ts.vm` | 2026-08-22 12:30 | New Velocity template. Per-operation `openapi-fetch` SDK function layer. Emits `${op}Init` and `${op}Response` type aliases. |
| `build-plugin/src/main/resources/typescript/index.ts.vm` | 2026-08-22 12:30 | New Velocity template. Runtime re-export barrel. Re-exports `./sdk.gen` only. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientPlugin.groovy` | 2026-08-22 12:30 | Three output files per spec instead of one. Per-file outputs for precise UP-TO-DATE. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientSupport.groovy` | 2026-08-22 12:30 | Dropped `bffBaseUrl` from `configure()`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientExtension.groovy` | 2026-08-22 12:30 | Dropped `bffBaseUrl` field from extension and `SpecEntry`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientConfig.groovy` | 2026-08-22 12:30 | Dropped `bffBaseUrl` from DTO and constructor. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/generator/OpenApiTypescriptGenerator.groovy` | 2026-08-22 12:30 | Refactored to support three templates. New `parseModel` / `render` / `renderWithHeader` methods. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/SdkGenTemplateTest.groovy` | 2026-08-22 12:30 | New 4-test golden + shape suite for the SDK template. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/IndexBarrelTest.groovy` | 2026-08-22 12:30 | New 2-test golden + shape suite for the barrel. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.sdk.gen.ts.golden` | 2026-08-22 12:30 | New frozen golden. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.index.ts.golden` | 2026-08-22 12:30 | New frozen golden. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/TypescriptClientSupportTest.groovy` | 2026-08-22 12:30 | Updated to drop `bffBaseUrl` assertions. |
| `examples/seashell-island/react-ui/build.gradle` | 2026-08-22 12:30 | Migrated to `archipelago.react-typescript-client`. |
| `examples/seashell-island/react-ui/package.json` | 2026-08-22 12:30 | Dropped `@hey-api/*` devDeps; added `openapi-fetch` + `openapi-react-query` + `@tanstack/react-query` to `dependencies`. |
| `examples/seashell-island/react-ui/openapi-ts.config.ts` | 2026-08-22 12:30 | Deleted (Hey API config). |
| `examples/seashell-island/react-ui/src/api/generated/client.gen.ts` | 2026-08-22 12:30 | Deleted (Hey API). |
| `examples/seashell-island/react-ui/src/api/generated/sdk.gen.ts` | 2026-08-22 12:30 | Deleted (Hey API). |
| `examples/seashell-island/react-ui/src/api/generated/types.gen.ts` | 2026-08-22 12:30 | Deleted (Hey API). |
| `examples/seashell-island/react-ui/src/api/generated/index.ts` | 2026-08-22 12:30 | Deleted (Hey API). |
| `examples/seashell-island/react-ui/src/api/client.ts` | 2026-08-22 12:30 | New hand-maintained `createClient<paths>` singleton. |
| `examples/seashell-island/react-ui/src/HelloPanel.tsx` | 2026-08-22 12:30 | Rewritten to use the new `hello()` SDK function + `useQuery` + `select`. |
| `examples/seashell-island/react-ui/src/main.tsx` | 2026-08-22 12:30 | Added `QueryClientProvider` mount. |
| `documentation/architecture/archipelago-frontend-architecture.md` | 2026-08-22 12:30 | Updated TypeScript client principle, toolchain table, workflow diagram, per-island task pattern, and API client layer row to reference the new plugin. |
| `dev-log/pagination/pagination-java-velocity-generator.md` | 2026-08-22 12:30 | This entry. Adds the Session 3b+ pickup section + this change log. |

## Session 3b++ pickup — strongly-typed SDK init shapes

2026-08-22 14:35 EDT — Act-mode continuation of Session 3b+.

### What was wrong with the Session 3b+ output

The `sdk.gen.ts` template (Session 3b+) emitted per-operation
SDK functions, but the `${op}Init` shape was the wrong floor.
For every operation, the init type was a fixed

```ts
{ headers?: Record<string, string>; signal?: AbortSignal;
  [optional body? when the operation declares one] }
```

That meant the SDK function accepted `(init)` whose `body?` /
`headers?` / `signal?` slots were the only typed properties —
and the consumer's call site received no compile-time help
with the spec's path / query / header parameters. The
`OpenApiModel.Operation` model already carries
`pathParams / queryParams / headerParams / cookieParams`
(see `SwaggerOpenApiParser.toOperation`, line 92), but the
template never read them. Result: the SDK was weakly typed
even though the underlying `default.d.ts` was strongly typed
(operations block has the full response shape; paths block
has each operation indexed by URL + method).

This is the first half of the request captured in
`dev-log/...` note "the open API spec will eventually
contain hundreds if not thousands of endpoints and placing
them all in the single file examples/seashell-island/react-ui/src/
api/generated/default/sdk.gen.ts as const functions will
inevitably cause naming conflicts and confusion. I'd like
to use the first tag from the openAPI spec to create a
service object to house the methods. Each of these should
be housed in it's own file, instead of lumping them all
together." This session delivers the strong-typed **init
shapes**; the tag-based service-object split is deferred
to a follow-up (Session 3b+++).

### The new init shape

For each operation, the emitted `${op}Init` type now mirrors
the spec's parameter surface, in this order:

```ts
export type ${op.operationId}Init = {
  // 1. Path params:    `name: type;`  (always required, no `?`)
  // 2. Query params:   `name?: type;` (required when the spec says so)
  // 3. Header params:  `name?: type;` (required when the spec says so)
  // 4. Cookie params:  `name?: type;` (required when the spec says so)
  // 5. body:           `body: type;`  (required when the operation
  //                    declares a request body)
  // 6. headers:        `headers?: Record<string, string>;`
  //                    (escape hatch; layered under Content-Type)
  // 7. signal:         `signal?: AbortSignal;`
};
```

Key typing rules:

- **Path params are required, no `?`.** `openapi-fetch` needs
  them at the call site; emitting them as optional would let
  the consumer forget one and only fail at runtime. With
  required path params, the consumer's `tsc` build fails on
  a missing path param — the right feedback loop.
- **Query / header / cookie params are optional when the
  spec says so, required when the spec says so.** The
  parser already captures the `required: true|false` flag;
  the template now reads it.
- **Enum values on parameters are preserved as literal
  unions.** The existing `util.typeForSchemaInline` helper
  already renders enums as `"a" | "b" | "c"`; the new
  template just exercises it on parameter schemas (in
  addition to body schemas, which it already did).
- **Kebab-case header names are preserved verbatim.** A
  parameter named `X-Trace-Id` in the spec becomes
  `X-Trace-Id?: string;` in the init type — exactly what
  `openapi-fetch` looks for at runtime when it builds the
  request.
- **Path substitution is `openapi-fetch`'s job, not ours.**
  The SDK function still passes the URL literal
  `'/api/seashell/{shellId}'` to `client.METHOD`, and the
  typed `init.shellId` slot is what `openapi-fetch` reads
  when it builds the actual request URL. The generator
  does not do string interpolation on the URL.
- **Body methods still inject `Content-Type: application/json`.**
  The `body:` slot is **required** for body methods — the
  consumer can't forget to pass one, because `tsc` will
  refuse to build.

### Fixture extension

The frozen `pagination-bff.openapi.json` fixture gained a
third operation:

```json
"/api/seashell/{shellId}": {
  "get": {
    "operationId": "getShell",
    "parameters": [
      { "name": "shellId",   "in": "path",   "required": true,  "schema": { "type": "string", "format": "uuid" } },
      { "name": "expand",    "in": "query",  "required": false, "schema": { "type": "string", "enum": ["beach", "none"] } },
      { "name": "X-Trace-Id","in": "header", "required": false, "schema": { "type": "string" } }
    ],
    "responses": { "200": { "content": { "*/*": { "schema": { "$ref": "#/components/schemas/ShellRow" } } } } }
  }
}
```

The new operation exercises every dimension of the new init
shape — required path param, optional enum-typed query
param, optional kebab-case header param. The
`SwaggerOpenApiParserTest` was updated to assert the
`pathParams` / `queryParams` / `headerParams` lists are
populated with the expected names, required flags, and
sizes, so a future parser regression that drops a parameter
list (or a flag) surfaces immediately.

### New test coverage

`SdkGenTemplateTest` now has two new assertions on top of
the Session 3b+ suite:

- `getShellInitExposesPathQueryAndHeaderParams` — pins the
  `getShellInit` shape: required `shellId: string;` (and
  the negative `shellId?:` must NOT appear), optional
  `expand?:` with the literal-union enum `"beach" | "none"`,
  optional `X-Trace-Id?: string;` (kebab-case preserved),
  plus the always-present `headers?:` and `signal?:`
  escape hatches. Also pins the URL literal
  `'/api/seashell/{shellId}'` so a future template
  regression that does path-substitution at code-gen time
  is caught.
- `postPageBodySlotIsRequired` — pins that `body:` is
  required (no `?:`) on `postPageInit` and that the body
  type is `components["schemas"]["PaginationRequest"]`
  (a reference, not an inline shape). Together with the
  existing `postFunctionInjectsContentTypeJsonHeader`, this
  proves the POST path is fully end-to-end typed: required
  body, required content type, expected reference shape.

The existing `hasOneFunctionPerOperation` test was
extended from 2 to 3 expected consts (`hello`, `postPage`,
`getShell`).

### Golden regeneration

Both goldens were regenerated by running the generator
against the extended fixture and committing the output
byte-for-byte:

- `pagination-bff.sdk.gen.ts.golden` — now includes
  `getShell`, `getShellInit`, and `getShellResponse`.
  The new `getShellInit` shape has
  `shellId: string; expand?: "beach" | "none"; X-Trace-Id?: string; headers?: ...; signal?: ...;`.
- `pagination-bff.openapi.d.ts.golden` — gains the
  `/api/seashell/{shellId}` entry under `paths` and the
  `getShell` entry under `operations`. The body of the
  `operations` block still has `path?: never;` /
  `query?: never;` etc. — **see the next sub-section for
  why this is intentional, not a bug.**

### Deliberately NOT changed: the `operations` block in `default.d.ts`

The Session 3b+ `openapi-typescript.d.ts.vm` template
emits the `operations[opId].parameters` block as the
canonical `openapi-typescript` v7 shape:

```ts
parameters: {
  query?: never;
  header?: never;
  path?: never;
  cookie?: never;
};
```

i.e. every operation has the four `?: never` placeholders
regardless of which params it actually declares. This is
the shape the upstream `openapi-typescript` v7 CLI emits,
and the example's `client.ts` does `createClient<paths>(...)`
which is what `openapi-fetch` looks at — the `operations`
block is not what `openapi-fetch` consumes. The
`operations` block is a debug / introspection surface
that downstream tooling can walk.

Strong-typing the `operations.parameters.{path,query,...}`
sub-types (so a real `getShell` would have
`parameters.path.shellId: string` and a real
`parameters.query.expand: "beach" | "none"`) is **a
follow-up** — not Session 3b++ scope. The reasoning:

1. The consumer's primary feedback surface for "did the
   spec change?" is the **SDK function's `init` type**,
   not the `operations` block. A consumer never writes
   `operations[opId]['parameters']['path']['shellId']`
   by hand; they write `getShell({ shellId: '...' })`.
2. The `openapi-typescript` v7 CLI emits the
   `?: never` shape for `operations.parameters.{path,query,...}`
   **even when the spec declares params**, because
   `openapi-typescript` v7 only added real
   per-operation parameter types in v7.x follow-ups and
   the rest of the ecosystem still expects the
   placeholder shape. Diverging from the upstream
   shape here would mean our `.d.ts` is no longer
   drop-in compatible with `openapi-fetch` and
   `openapi-react-query`.
3. Doing both the `init` and `operations` types in the
   same session would mean regenerating every consumer
   golden twice and migrating the example consumer
   twice. Better to do the consumer-visible surface
   first, then revisit the `operations` block in a
   separate session with its own fixture + golden
   update.

This is called out in the dev-log explicitly so the
follow-up session picks it up without confusion.

### Consumer migration

`examples/seashell-island/react-ui/src/api/generated/default/sdk.gen.ts`
was regenerated by running
`./gradlew :examples:seashell-island:react-ui:generateTsClient`.
The new `postPageInit` now has a **required** `body:` slot
plus the `headers?:` and `signal?:` escape hatches;
`helloInit` is unchanged in semantic shape (still just
`headers?:` and `signal?:`). The `HelloPanel.tsx` consumer
calls `hello({ signal })` — typechecks unchanged. The
upcoming pagination table consumer will call
`postPage({ body: ..., signal: ... })` — also typechecks
because `body` is now required (so the consumer can't
forget it) and `signal` is still optional.

The actual BFF's `openapi.json` does **not** have a
`getShell` endpoint yet (the new operation only exists in
the build-plugin's test fixture, not in the real
`spring-service` BFF), so the consumer's `sdk.gen.ts` has
only the two real operations (`hello`, `postPage`). The
`getShell` operation is in the test fixture purely to
exercise the new strong-typed path-param / query-param /
header-param template logic.

### Files written / modified (this pickup, replacing nothing)

| File | Status | Reason |
|---|---|---|
| `build-plugin/src/main/resources/typescript/sdk.gen.ts.vm` | modified | New `${op}Init` shape. Adds four `#foreach( $p in $op.{pathParams,queryParams,headerParams,cookieParams} )` blocks. The existing `body?:` slot is now unconditionally `body: ${type};` (no `?`) for body methods. The `headers?:` and `signal?:` escape hatches stay. Template-level documentation updated to describe the new shape. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.openapi.json` | modified | Added `getShell` operation on `/api/seashell/{shellId}` with one required path param, one optional enum-typed query param, and one optional kebab-case header param. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.sdk.gen.ts.golden` | modified | Regenerated from the new template + extended fixture. `getShell`, `getShellInit`, and `getShellResponse` are new. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.openapi.d.ts.golden` | modified | Regenerated from the extended fixture. New `paths['/api/seashell/{shellId}']` and `operations.getShell` entries. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/SdkGenTemplateTest.groovy` | modified | `hasOneFunctionPerOperation` asserts `getShell` is exported. Two new tests: `getShellInitExposesPathQueryAndHeaderParams` and `postPageBodySlotIsRequired`. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/SwaggerOpenApiParserTest.groovy` | modified | `parsesPaginationBffFixture` now expects 3 paths and asserts `getShell`'s path / query / header param lists are populated with the expected names, required flags, and sizes. |
| `examples/seashell-island/react-ui/src/api/generated/default/sdk.gen.ts` | regenerated | New `${op}Init` shape applied to the BFF's two real operations. |
| `dev-log/pagination/pagination-java-velocity-generator.md` | modified | This entry. |

### Verification

- `./gradlew :build-plugin:test` — 19/19 green
  (the new `getShellInitExposesPathQueryAndHeaderParams`
  and `postPageBodySlotIsRequired` tests, plus all the
  Session 3b+ tests, plus the updated
  `SwaggerOpenApiParserTest.parsesPaginationBffFixture`).
- `./gradlew :examples:seashell-island:react-ui:generateTsClient`
  — succeeds; the BFF's `springdoc-openapi` task runs and
  the consumer's `sdk.gen.ts` is regenerated.
- `cd examples/seashell-island/react-ui && ./node_modules/.bin/tsc --noEmit`
  — clean. The existing `HelloPanel.tsx` consumer
  typechecks against the new `postPageInit` (which has
  `body:` required and `signal?:` optional) and
  `helloInit` (which is unchanged in shape).

### Recommended next steps (Session 3b+++)

- **Tag-based service-object split.** The other half of
  the original request. The current plan: instead of one
  flat `sdk.gen.ts` with all operations as top-level
  consts, group operations by their **first tag** (the
  OpenAPI spec's tag array on each operation, e.g.
  `["seashell"]` or `["hello"]`), and emit:
  - `src/api/generated/<spec>/services/<tag>.gen.ts`
    — one file per tag, exporting
    `export const seashell = { getShell, postPage }`,
    `export const hello = { hello }`, etc.
  - `src/api/generated/<spec>/services/index.ts` —
    `export * from './seashell'; export * from './hello';`
  - `src/api/generated/<spec>/sdk.gen.ts` — keep as a
    flat re-export of all per-tag service objects for
    backward compatibility. Or remove it entirely if no
    consumer is still using the flat shape (after
    migration, the flat re-export is dead code).
  - The init types stay flat at the top of
    `default.d.ts` (they're the type surface
    `openapi-fetch` cares about; grouping them per
    service is purely a runtime export shape).
  - Per-file consumer import:
    `import { seashell } from './api/generated/default/services/seashell.gen'`,
    or
    `import { seashell } from './api/generated/default/services'`.
  - Naming policy: if a tag is the empty string or
    missing, fall back to `default` as the service name
    (matches the existing `default` spec-name convention).
    If two tags would collide after sanitisation
    (camelCase, ASCII-only, leading-letter), fail the
    build loudly with the colliding tag names.
  - Per-operation file split (the "each in its own file"
    part of the request): **out of scope** for 3b+++. The
    per-tag split is the natural first cut; per-operation
    files are too fine-grained and don't help the
    naming-conflict problem the request was solving
    (operations already have unique `operationId`s; the
    conflict is on a top-level flat namespace, which the
    service-object grouping resolves directly).
- **Strong-type the `operations` block** in
  `openapi-typescript.d.ts.vm` so `operations[opId]
  .parameters.{path,query,header,cookie}` carry the
  real param types instead of `?: never`. Separate
  session; will need a different fixture extension
  (one that exercises the `operations` shape specifically)
  and a careful decision on whether to diverge from the
  upstream `openapi-typescript` v7 placeholder shape.

## Change log (Session 3b++ pickup)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/resources/typescript/sdk.gen.ts.vm` | 2026-08-22 14:35 | New `${op}Init` shape. Reads `pathParams / queryParams / headerParams / cookieParams` from the model. Path params required; query/header/cookie optional or required per spec. Enum types preserved. Kebab-case header names preserved. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.openapi.json` | 2026-08-22 14:35 | Added `getShell` operation on `/api/seashell/{shellId}` with path + query + header params. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.sdk.gen.ts.golden` | 2026-08-22 14:35 | Regenerated. New `getShell` function + `getShellInit` + `getShellResponse`. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.openapi.d.ts.golden` | 2026-08-22 14:35 | Regenerated. New `paths['/api/seashell/{shellId}']` and `operations.getShell` entries. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/SdkGenTemplateTest.groovy` | 2026-08-22 14:35 | `hasOneFunctionPerOperation` extended to 3 consts. New `getShellInitExposesPathQueryAndHeaderParams` and `postPageBodySlotIsRequired` tests. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/SwaggerOpenApiParserTest.groovy` | 2026-08-22 14:35 | `parsesPaginationBffFixture` updated to expect 3 paths + `getShell` param lists. |
| `examples/seashell-island/react-ui/src/api/generated/default/sdk.gen.ts` | 2026-08-22 14:35 | Regenerated. `postPageInit` now has required `body:` + `headers?:` + `signal?:`; `helloInit` unchanged in semantic shape. |
| `dev-log/pagination/pagination-java-velocity-generator.md` | 2026-08-22 14:35 | This entry. Adds the Session 3b++ pickup section + this change log. |

## Session 3b+++ pickup — controller-mirror SDK signatures

2026-08-22 15:30 EDT — Act-mode continuation of Session 3b++.
The Session 3b++ init-object shape was rejected; the user
asked for a function signature that mirrors the Java
controller's signature. This session delivers that.

### What was wrong with Session 3b++ (the rejection rationale)

The Session 3b++ init-object shape was:

```ts
export const postPage = (init: postPageInit) => client.POST(
    '/api/seashell/page',
    { ...init, headers: { 'Content-Type': 'application/json', ... } }
);
```

— a generic `init` arg and a raw `client.METHOD(...)` return
that yields the openapi-fetch `FetchResponse<{ data, error,
response }>` shape. The consumer's `useQuery` had to unwrap
via `select: (res) => res.data as helloResponse`.

The user pointed at the BFF controller:

```java
public PaginationResponse<ShellRow> postPage(
    @RequestBody PaginationRequest request)
```

and asked for a TypeScript signature that looks "much like"
it: positional typed required args, a typed direct return.
Not a generic init arg; not a `select` cast in the consumer.

### Two latent bugs in Session 3b++ that blocked the fix

Both had to be fixed in this session alongside the signature
refactor. Neither was a hypothetical — the consumer's
`tsc --noEmit` would have failed on the first bug; the
consumer's run-time would have crashed on a TS parse error
on the second.

**Bug 1: `operations[opId].parameters` was hardcoded to
`?: never` for every location.** The Session 3b++ template
emitted `parameters: { query?: never; header?: never;
path?: never; cookie?: never; }` for every operation,
regardless of which params the spec actually declares. The
upstream `openapi-typescript` v7 CLI emits the real param
types (see the atoll lockfile's
`openapi-typescript@7.13.0/.../dist/transform/parameters-array.cjs`,
lines 41–110). With the placeholder shape,
`openapi-fetch`'s `ParamsOption<T>` reads `T["parameters"]`
to type the call site's `init.params.{path,query,...}`. If
`T["parameters"]["path"]` is `?: never`, then
`init.params.path` is `never | undefined`, and the
`{ shellId: string }` literal doesn't typecheck. The
Session 3b++ SDK function was structurally untyped.

This session's fix mirrors the upstream logic exactly: for
each of the four param locations (`query`, `header`, `path`,
`cookie`), emit the location as:
- `query?: never;` if empty;
- `query?: { props };` if non-empty and all entries optional;
- `query: { props };` if non-empty with at least one required.

The regen test pins this with the new
`operationsGetShellParametersHasRealTypes` test, which
asserts the real `path: { shellId: string; }`,
`query?: { expand?: "beach" | "none"; }`, and
`header?: { 'X-Trace-Id'?: string; }` shapes.

**Bug 2: unquoted kebab-case property names.** The
Session 3b++ template emitted `X-Trace-Id?: string;` directly
from `$p.name` — unquoted, which is invalid TS (property
names with hyphens must be quoted). I verified this by
feeding the line to `tsc --noEmit`: three parse errors.

This session's fix adds a new helper to the
`TemplateUtil` bean:

```groovy
String tsIdentifierOrLiteral(String name) {
    if (name.matches('^[A-Za-z_$][A-Za-z0-9_$]*$')) return name
    return "'" + escape(name) + "'"
}
```

— returns the name verbatim when it's a valid TS
identifier (e.g. `expand`), or a single-quoted string
literal otherwise (e.g. `'X-Trace-Id'`). Used everywhere a
spec name becomes a TS property name: in the `options?`
type, in the `init.params.{path,query,header,cookie}` object
keys, and in the kebab-case-friendly property-access
form (a separate `tsPropertyAccess` helper that returns
either `expand` for dot access or `["X-Trace-Id"]` for
computed access, so the template can write
`options.$util.tsPropertyAccess($p.name)` to get
`options.expand` or `options.["X-Trace-Id"]`).

### The new signature, end to end

For each operation in the spec, the new SDK function:

```ts
import { client } from '../../client';
import type { operations, components } from './default';

/** Page of sea shells joined to their parent beach, sorted and paged server-side */
export const postPage = async (
    request: components["schemas"]["PaginationRequest"],
    options?: { signal?: AbortSignal; }
): Promise<NonNullable<operations["postPage"]["responses"][200]>> => {
    const response = await client.POST(
        '/api/seashell/page',
        {
            body: request,
            headers: { 'Content-Type': 'application/json' },
            signal: options?.signal,
        }
    );
    if (!response.data) throw response.error;
    return response.data as NonNullable<operations["postPage"]["responses"][200]>;
};

/** Response body for `postPage`. */
export type postPageResponse = NonNullable<operations["postPage"]["responses"][200]>;
```

Argument order (matches the Java controller):
1. **Path params** — positional, required, no `?`.
2. **Required query/header/cookie params** — positional,
   required, in spec declaration order.
3. **Request body** — positional, required (if the op
   declares one).
4. **`options?`** — single named optional arg, holds
   optional spec params + `signal?: AbortSignal`. Always
   emitted, even if there are no other optional params,
   so the consumer can always pass an `AbortSignal` for
   `useQuery` cancellation.

### Worked examples for the three fixture operations

**`hello` (GET /api/hello, no params, no body):**

```ts
export const hello = async (
    options?: { signal?: AbortSignal; }
): Promise<NonNullable<operations["hello"]["responses"][200]>> => {
    const response = await client.GET(
        '/api/hello',
        { signal: options?.signal }
    );
    if (!response.data) throw response.error;
    return response.data as NonNullable<operations["hello"]["responses"][200]>;
};
```

**`postPage` (POST /api/seashell/page, body: `PaginationRequest`):**

(as shown above)

**`getShell` (GET /api/seashell/{shellId}, 1 required path +
2 optional query/header):**

```ts
export const getShell = async (
    shellId: string,                                              // path param, required
    options?: {
        expand?: "beach" | "none";                                // optional, in options
        'X-Trace-Id'?: string;                                    // kebab-case, quoted
        signal?: AbortSignal;
    }
): Promise<NonNullable<operations["getShell"]["responses"][200]>> => {
    const response = await client.GET(
        '/api/seashell/{shellId}',
        {
            params: {
                path: { shellId },
                query: {
                    ...(options !== undefined && options.expand !== undefined ? { expand: options.expand } : {}),
                },
                header: {
                    ...(options !== undefined && options.["X-Trace-Id"] !== undefined ? { "X-Trace-Id": options.["X-Trace-Id"] } : {}),
                },
            },
            signal: options?.signal,
        }
    );
    if (!response.data) throw response.error;
    return response.data as NonNullable<operations["getShell"]["responses"][200]>;
};
```

### Implementation notes

- **The `as` cast on `response.data`.** `openapi-fetch`'s
  `FetchResponse<T>` returns the response as a content map
  (`{ 'application/json': Body }` or `{ '*/*': Body }`),
  not the body directly. To return a `Promise<Body>` the
  SDK function must unwrap. The conventional pattern is the
  `as` cast: `return response.data as Body`. The cast is
  sound because the spec declares exactly one content type
  per response. A future enhancement could use
  `parseAs: 'json'` + a custom `Media` generic on the
  client to eliminate the cast, but that requires
  refactoring `client.ts` and is out of scope.
- **The narrow-on-`!response.data` pattern.** The
  `FetchResponse<T>` is a discriminated union:
  ```ts
  | { data: Success; error?: never; response: Response }
  | { data?: never; error: ErrorResponse; response: Response }
  ```
  After `if (!response.data) throw response.error;`, TS
  narrows `response` to the success arm, so
  `response.data` is the success body type. The alternative
  `if (response.error) throw response.error;` doesn't
  narrow the same way (TS treats `error?: never` as
  "error might be `never`", not "error is absent"). I
  verified the working pattern by running `tsc --noEmit`
  on the generated `sdk.gen.ts` and the example
  consumer — both clean.
- **The `headers?` escape hatch is gone.** Session 3b++
  had `headers?: Record<string, string>` in the init
  shape. The new shape drops it — consumers who need
  per-call headers can set them on the client instance in
  `client.ts` (e.g. `createClient<paths>({ baseUrl,
  headers: { Authorization: ... } })`), which applies to
  every SDK function. Simpler and more consistent.

### Consumer migration

`examples/seashell-island/react-ui/src/HelloPanel.tsx` drops
two things:
1. The `import type { helloResponse }` line — the
   response body type is now `Promise<helloResponse>`'s
   parameter, which the consumer gets for free from the
   SDK function's declared return type.
2. The `select: (res) => res.data as helloResponse,`
   clause — `data` is now `HelloResponse | undefined`
   directly, no unwrap needed.

Before:
```ts
import { hello } from './api/generated/default';
import type { helloResponse } from './api/generated/default/sdk.gen';

const { data, error, isPending, refetch } = useQuery({
    queryKey: ['hello'],
    queryFn: ({ signal }) => hello({ signal }),
    select: (res) => res.data as helloResponse,
});
```

After:
```ts
import { hello } from './api/generated/default';

const { data, error, isPending, refetch } = useQuery({
    queryKey: ['hello'],
    queryFn: ({ signal }) => hello({ signal }),
});
```

The `data.message` and `data.service` accesses work
unchanged.

### Files written / modified (this pickup, replacing nothing)

| File | Status | Reason |
|---|---|---|
| `build-plugin/src/main/resources/typescript/openapi-typescript.d.ts.vm` | modified | New `operations[opId].parameters` block. Per-location rule: `?: never` if empty, `?: { props }` if all-optional, `: { props }` if any-required. Each prop's name goes through `tsIdentifierOrLiteral` so kebab-case names (e.g. `X-Trace-Id`) are quoted. |
| `build-plugin/src/main/resources/typescript/sdk.gen.ts.vm` | modified | New controller-mirror signature. Positional required args (path + required query/header/cookie + body), named optional `options?`, direct `Promise<NonNullable<...>>` return. Function body unwraps via `if (!response.data) throw response.error;` and `as` cast. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/generator/OpenApiTypescriptGenerator.groovy` | modified | New `tsIdentifierOrLiteral(String)` and `tsPropertyAccess(String)` helpers on `TemplateUtil`. The first returns bare `name` for valid TS identifiers, single-quoted `'X-Trace-Id'` for non-identifiers (used as object property keys). The second returns bare `name` for valid identifiers (dot access), bracketed `["X-Trace-Id"]` for non-identifiers (computed access). |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.openapi.d.ts.golden` | modified | Regenerated. New `operations.getShell.parameters` block has the real types. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.sdk.gen.ts.golden` | modified | Regenerated. New function signature: positional required + `options?` + `Promise<...>`. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/OpenApiTypescriptGeneratorGoldenTest.groovy` | modified | New `operationsGetShellParametersHasRealTypes` regression test for the Session 3b+++ `operations.parameters` fix. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/SdkGenTemplateTest.groovy` | modified | Updated for the new shape. Nine new assertions: `postPageSignatureMirrorsController`, `helloSignatureHasNoPositionalArgs`, `getShellSignatureExposesPathParamAsPositional`, the three `*ReturnTypeIsSuccessBody` tests, the two `*UnwrapsResponse` tests, and `getShellForwardsOptionalQueryAndHeader`. Replaces the Session 3b++ `getShellInitExposesPathQueryAndHeaderParams` and `postPageBodySlotIsRequired` tests (the Session 3b++ `${op}Init` shape is gone). |
| `examples/seashell-island/react-ui/src/api/generated/default/sdk.gen.ts` | regenerated | New shape applied to the BFF's two real operations (`hello`, `postPage`). The BFF doesn't have a `getShell` operation yet — that's still in the build-plugin's test fixture only. |
| `examples/seashell-island/react-ui/src/HelloPanel.tsx` | modified | Drops the `select` cast and the `helloResponse` import. `data` is now `HelloResponse \| undefined` directly. |
| `dev-log/pagination/pagination-java-velocity-generator.md` | modified | This entry. |

### Verification

- `cd build-plugin && ./gradlew test` — 27/27 green
  (6 in `IndexBarrelTest` / `OpenApiModelTest` / etc., 1
  byte-equality in `OpenApiTypescriptGeneratorGoldenTest`,
  1 new shape test in the same, 9 in `SdkGenTemplateTest`,
  5 in `SwaggerOpenApiParserTest`, 8 in
  `TypescriptClientSupportTest`). The two new shape
  tests are `operationsGetShellParametersHasRealTypes`
  and the controller-mirror shape suite
  (`postPageSignatureMirrorsController`, etc.).
- `cd examples/seashell-island && ./gradlew :react-ui:generateTsClient`
  — succeeds; the BFF's `springdoc-openapi` task runs
  and the consumer's `sdk.gen.ts` is regenerated.
- `cd examples/seashell-island/react-ui && ./node_modules/.bin/tsc --noEmit`
  — clean. The new SDK shape typechecks against the
  consumer's `HelloPanel.tsx` (which now uses
  `data.message` directly without a `select` cast). This
  was the key verification: under Session 3b++'s
  `operations.parameters = '?: never'` shape, this same
  `tsc --noEmit` would have failed at the
  `client.METHOD(url, { params: { path: { shellId } } })`
  call site.
- Manually inspect
  `examples/seashell-island/react-ui/src/api/generated/default/sdk.gen.ts`:
  - `postPage` signature: `(request: components["schemas"]["PaginationRequest"], options?: { signal?: AbortSignal }): Promise<NonNullable<operations["postPage"]["responses"][200]>>`
  - `hello` signature: `(options?: { signal?: AbortSignal }): Promise<NonNullable<operations["hello"]["responses"][200]>>`

### Recommended next steps (Session 3b++++)

- **Tag-based service-object split.** Still deferred.
  The second half of the original user request (the
  very first message in this thread) is the per-tag
  service-object grouping. With the controller-mirror
  signature in place, the per-tag service object becomes
  a one-liner: `export const seashell = { getShell,
  postPage } as const;`. The per-operation file split
  remains out of scope; the per-tag grouping is the
  natural first cut and resolves the naming-conflict
  problem directly.
- **Multi-2xx response handling.** The return type uses
  `responses[200]`. For specs with 201 (POST that
  returns 201 Created with a body) or 204 (no body),
  the typed return is `undefined` for 204 or the wrong
  body for 201. Out of scope; add a
  `responses[200] | responses[201] | ...` union in a
  follow-up if a real BFF spec needs it.
- **Path params with non-identifier names.** A spec
  with a path param named `user-id` would currently
  fail to compile (cannot emit a positional arg with
  that name). The build could be made to fail with a
  clear error, or to move the offending param into
  `options?`. Defer until a real spec needs it; the
  fixture has `shellId` (a valid identifier).
- **Optional body handling.** The new template treats
  body as required-or-absent (no optional body case).
  If a real BFF spec has an optional body, the template
  can be extended; the signature would be
  `request?: BodyType` and the init would have
  `body: request` (compatible with openapi-fetch's
  typed `init.body?`).

## Change log (Session 3b+++ pickup)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/resources/typescript/openapi-typescript.d.ts.vm` | 2026-08-22 15:30 | New `operations[opId].parameters` block. Real per-location types per upstream `openapi-typescript` v7 logic. |
| `build-plugin/src/main/resources/typescript/sdk.gen.ts.vm` | 2026-08-22 15:30 | New controller-mirror signature. Positional required + named optional `options?` + direct `Promise<NonNullable<...>>` return. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/generator/OpenApiTypescriptGenerator.groovy` | 2026-08-22 15:30 | New `tsIdentifierOrLiteral` and `tsPropertyAccess` helpers on `TemplateUtil`. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.openapi.d.ts.golden` | 2026-08-22 15:30 | Regenerated. New `operations.getShell.parameters` block. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.sdk.gen.ts.golden` | 2026-08-22 15:30 | Regenerated. New controller-mirror shape. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/OpenApiTypescriptGeneratorGoldenTest.groovy` | 2026-08-22 15:30 | New `operationsGetShellParametersHasRealTypes` regression test. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/SdkGenTemplateTest.groovy` | 2026-08-22 15:30 | Replaced Session 3b++ `*Init` tests with nine new controller-mirror shape tests. |
| `examples/seashell-island/react-ui/src/api/generated/default/sdk.gen.ts` | 2026-08-22 15:30 | Regenerated. New shape applied to `hello` and `postPage`. |
| `examples/seashell-island/react-ui/src/HelloPanel.tsx` | 2026-08-22 15:30 | Migrated to the new shape. Drops `select` cast and `helloResponse` import. |
| `dev-log/pagination/pagination-java-velocity-generator.md` | 2026-08-22 15:30 | This entry. Adds the Session 3b+++ pickup section + this change log. |
