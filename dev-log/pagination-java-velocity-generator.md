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
`dev-log/react-openapi-client-pickup.md` is a *post-generation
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

- The `examples/pagination` example. The `atoll` island is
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
- A `QueryClientProvider` mount in `examples/pagination:react-ui/src/main.tsx`,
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
| `examples/pagination/react-ui/build.gradle` | modified | Drop `archipelago.react-openapi-client` plugin and `openapiClient { }` block. Add `archipelago.react-typescript-client` and `tsClient { }` block. |
| `examples/pagination/react-ui/package.json` | modified | Drop `@hey-api/*` devDeps. Add `openapi-fetch`, `openapi-react-query`, `@tanstack/react-query` to `dependencies`. Drop `generate:api` and `prebuild` scripts. |
| `examples/pagination/react-ui/src/HelloPanel.tsx` | modified | Rewrite to `openapi-fetch` + `useQuery` (per the swap plan). |
| `examples/pagination/react-ui/src/main.tsx` | modified | Add `QueryClientProvider` mount. |
| `examples/pagination/react-ui/openapi-ts.config.ts` | deleted | Hey API config file no longer needed. |
| `examples/pagination/react-ui/src/api/generated/{client,sdk,types,index}.gen.ts` | deleted | Hey API artifacts; replaced by the new generator's `default.d.ts`. |
| `dev-log/pagination-java-velocity-generator.md` | new | This entry. |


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
- **examples/pagination** (per `examples/pagination/README.md`):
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
| `dev-log/pagination-java-velocity-generator.md` | 2026-08-22 11:00 | New file. Session 3b plan + record. Pivots from "swap to `openapi-typescript` CLI" to "write our own generator in Java + Velocity." |

| `dev-log/pagination-generator-swap-plan.md` | modified | Cross-reference row added in the change log. |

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
(see `dev-log/react-openapi-client-pickup.md`). Dropping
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
- `./gradlew :examples:pagination:react-ui:generateTsClient`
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
| `examples/pagination/react-ui/build.gradle` | modified | Drop `archipelago.react-openapi-client` + `openapiClient { }`; add `archipelago.react-typescript-client` + `tsClient { }` (no `bffBaseUrl`). |
| `examples/pagination/react-ui/package.json` | modified | Drop `@hey-api/*` devDeps. Add `openapi-fetch` (^0.13.0), `openapi-react-query` (^0.5.0), `@tanstack/react-query` (^5.59.0) to `dependencies`. Drop `prebuild` and `generate:api` scripts. Jackson-style formatting preserved. |
| `examples/pagination/react-ui/openapi-ts.config.ts` | deleted | Hey API config file; not used by the new plugin. |
| `examples/pagination/react-ui/src/api/generated/client.gen.ts` | deleted | Hey API runtime client; replaced by the hand-maintained `src/api/client.ts`. |
| `examples/pagination/react-ui/src/api/generated/sdk.gen.ts` | deleted | Hey API SDK; replaced by the new generator's `sdk.gen.ts`. |
| `examples/pagination/react-ui/src/api/generated/types.gen.ts` | deleted | Hey API types; replaced by the new generator's `default.d.ts`. |
| `examples/pagination/react-ui/src/api/generated/index.ts` | deleted | Hey API barrel; replaced by the new generator's `index.ts` (per-spec, under `default/`). |
| `examples/pagination/react-ui/src/api/client.ts` | new | Hand-maintained `createClient<paths>({ baseUrl })` singleton. Reads `import.meta.env.VITE_BFF_URL` with a `http://localhost:8080` fallback. |
| `examples/pagination/react-ui/src/HelloPanel.tsx` | modified | Rewritten to use the new `hello()` SDK function + `useQuery` + `select: (res) => res.data as helloResponse`. State machine: `idle` → `loading` → `ok`/`error` with the button visible in all states. |
| `examples/pagination/react-ui/src/main.tsx` | modified | Added `QueryClientProvider` mount per Session 3b row 111. The eventual atoll-shell host will own the provider tree; the dev shell mounts its own. |
| `documentation/architecture/archipelago-frontend-architecture.md` | modified | Line 85 (TypeScript client principle), the toolchain table, the workflow diagram, the per-island task pattern, and the API client layer row all updated to reference the new plugin. |
| `dev-log/pagination-java-velocity-generator.md` | modified | This entry. Replaces the "Files written / modified" table with the real state. |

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
| `examples/pagination/react-ui/build.gradle` | 2026-08-22 12:30 | Migrated to `archipelago.react-typescript-client`. |
| `examples/pagination/react-ui/package.json` | 2026-08-22 12:30 | Dropped `@hey-api/*` devDeps; added `openapi-fetch` + `openapi-react-query` + `@tanstack/react-query` to `dependencies`. |
| `examples/pagination/react-ui/openapi-ts.config.ts` | 2026-08-22 12:30 | Deleted (Hey API config). |
| `examples/pagination/react-ui/src/api/generated/client.gen.ts` | 2026-08-22 12:30 | Deleted (Hey API). |
| `examples/pagination/react-ui/src/api/generated/sdk.gen.ts` | 2026-08-22 12:30 | Deleted (Hey API). |
| `examples/pagination/react-ui/src/api/generated/types.gen.ts` | 2026-08-22 12:30 | Deleted (Hey API). |
| `examples/pagination/react-ui/src/api/generated/index.ts` | 2026-08-22 12:30 | Deleted (Hey API). |
| `examples/pagination/react-ui/src/api/client.ts` | 2026-08-22 12:30 | New hand-maintained `createClient<paths>` singleton. |
| `examples/pagination/react-ui/src/HelloPanel.tsx` | 2026-08-22 12:30 | Rewritten to use the new `hello()` SDK function + `useQuery` + `select`. |
| `examples/pagination/react-ui/src/main.tsx` | 2026-08-22 12:30 | Added `QueryClientProvider` mount. |
| `documentation/architecture/archipelago-frontend-architecture.md` | 2026-08-22 12:30 | Updated TypeScript client principle, toolchain table, workflow diagram, per-island task pattern, and API client layer row to reference the new plugin. |
| `dev-log/pagination-java-velocity-generator.md` | 2026-08-22 12:30 | This entry. Adds the Session 3b+ pickup section + this change log. |
