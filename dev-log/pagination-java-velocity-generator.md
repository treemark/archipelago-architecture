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
