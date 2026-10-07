# Class-per-tag SDK layout — implementation

## Summary

Implementing `dev-log/pagination/pagination-class-per-tag-sdk.md` in
`build-plugin/` and the pagination example. The flat
`sdk.gen.ts` is replaced by per-tag class files
(`services/<tag>.gen.ts`), a shared `types.gen.ts`, and
a `services/index.ts` barrel. The top-level `index.ts`
re-exports `./services` only. Consumers construct
`*Service` classes with their `openapi-fetch` `Client`.

## Recommended next steps

- (closed) Add `getFirstTag()` accessor on `Operation` and `uniqueTags()` model helper.
- (closed) Add `types.gen.ts.vm` template (shared domain types).
- (closed) Add `services.gen.ts.vm` template (per-tag class file).
- (closed) Wire generator for fan-out: `services/<tag>.gen.ts` per unique tag, plus `types.gen.ts`, `services/index.ts`, top-level `index.ts`.
- (closed) Replace `sdk.gen.ts.golden` with per-tag goldens + types/index goldens.
- (closed) Update `SdkGenTemplateTest` and `IndexBarrelTest` to assert the new shape.
- (closed) Regenerate `examples/seashell-island/react-ui/src/api/generated/default/` and delete `sdk.gen.ts`.
- (closed) Rewrite `HelloPanel.tsx` to use `HelloService(client).hello()`.

## Summary (continued 1)

A follow-up to the class-per-tag rewrite above. The previous
rewrite of `HelloPanel.tsx` was *intended* to be
button-driven (a single `<button>Call /api/hello</button>`
triggers the SDK call), but the bare `useQuery({...})` defaults
to `enabled: true`, which makes TanStack Query invoke
`queryFn` immediately on mount. The user observed `/api/hello`
firing on page load before any click, and the button was
effectively a "refetch" button, not a "fetch" button.

Fix: add `enabled: false` to the `useQuery` options. With
`enabled: false`, `queryFn` is not invoked on mount, the
query starts in a non-fetching state, and `refetch()` (called
from the button's `onClick`) becomes the *only* network
invocation. The `data` / `error` / `isPending` state machine
in the render block is unchanged — the button still
transitions `idle → loading → ok/error` as documented in the
file's docstring (lines 34-38). `tsc --noEmit` stays clean.

Side effects worth knowing:

- No initial `isPending` flash on mount (intentional).
- After the first click, navigating away and back won't
  re-fire `queryFn` automatically — the user has to click
  again. (Hard reload already discards the in-memory cache
  anyway since the Vite dev server has no persistence.)

## Summary (continued 2)

The first follow-up above added `enabled: false` to the
`useQuery` to suppress the auto-fire on mount. That fixed the
network-on-load symptom but introduced a second one: the
button rendered as grayed-out with the "Loading…" message
visible from first paint, no network call ever happened, and
clicks were no-ops. Diagnosis: in TanStack Query v5 + React
18 `StrictMode`, the disabled-observer `refetch()` from
`useQuery({ enabled: false })` latches `isPending: true` on
the first mount frame and never resolves — the observer is
born disabled, the fetch is never observed, and the
`StrictMode` unmount/remount cycle aborts any in-flight
`signal` mid-flight so the promise never settles.

Fix: switch from `useQuery` to `useMutation`. `useMutation`
is purpose-built for user-triggered fetches; it has no
`enabled`-driven observer lifecycle, so it has none of the
latching/abort issues. The destructure maps 1:1
(`isPending`/`data`/`error`/`mutate`), so the render block
stays essentially the same. The `signal` is now created
locally per click via `new AbortController().signal` and
handed to `mutate({ signal })` — this is the v5 idiomatic
shape (the `signal` is on the variables object, not a
top-level option). `tsc --noEmit` is clean. Manual smoke
test pending the user's confirmation.



## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/generator/OpenApiModel.groovy` | 2026-08-22 19:30 | Added `Operation.getFirstTag()` accessor (returns `tags[0]` or `'default'`). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/generator/OpenApiTypescriptGenerator.groovy` | 2026-08-22 19:30 | New template constants (`TYPES_GEN_TEMPLATE`, `SERVICES_TEMPLATE`, `SERVICES_HEADER`, `TYPES_GEN_HEADER`); `TemplateUtil` helpers (`uniqueTags`, `operationsForTag`, `pathKeyFor`, `pascalCase`, `classNameForTag`, `uniqueResponseAlias`, `typeForSchemaInlineAsNamedType`, `join`, `methodUpper`, `pascalCaseOperationId`); `generateTree` and `renderForTag` for fan-out. |
| `build-plugin/src/main/resources/typescript/types.gen.ts.vm` | 2026-08-22 19:30 | New template. One `export type` per `components.schemas` entry, refs resolved to bare type name. |
| `build-plugin/src/main/resources/typescript/services.gen.ts.vm` | 2026-08-22 19:30 | New template. One per-tag file. `<Tag>Service` class, one `*Init` interface and `*Response` alias per operation, one `async` method per operation with `Client<paths>`. |
| `build-plugin/src/main/resources/typescript/index.ts.vm` | 2026-08-22 19:30 | Now re-exports `./services` instead of `./sdk.gen`. |
| `build-plugin/src/main/resources/typescript/sdk.gen.ts.vm` | 2026-08-22 19:30 | Deleted. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientPlugin.groovy` | 2026-08-22 19:30 | `generateTsClient` task now calls `generateTree` for fan-out. Updated file constants + outputs. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/SdkGenTemplateTest.groovy` | 2026-08-22 19:30 | Deleted. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/ServicesGenTemplateTest.groovy` | 2026-08-22 19:30 | New: golden + shape tests for the per-tag class file (`seashell`, `hello`), the shared `types.gen.ts`, and the per-tag services barrel. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/IndexBarrelTest.groovy` | 2026-08-22 19:30 | Updated: barrel re-exports `./services`; does NOT re-export `./sdk.gen` (removed). |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/PerTagGeneratorSmokeTest.groovy` | 2026-08-22 19:30 | New: smoke tests for the `generateTree` fan-out (file presence, class shape, etc.) plus an opt-in helper test for regenerating goldens. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.services.seashell.gen.ts.golden` | 2026-08-22 19:30 | New golden (per-tag seashell class file). |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.services.hello.gen.ts.golden` | 2026-08-22 19:30 | New golden (per-tag hello class file). |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.services.index.ts.golden` | 2026-08-22 19:30 | New golden (per-tag services barrel). |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.types.gen.ts.golden` | 2026-08-22 19:30 | New golden (shared domain types). |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.index.ts.golden` | 2026-08-22 19:30 | Updated: re-exports `./services`. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.sdk.gen.ts.golden` | 2026-08-22 19:30 | Deleted. |
| `examples/seashell-island/react-ui/src/HelloPanel.tsx` | 2026-08-22 19:30 | Rewritten: constructs `new HelloService(client)` once at module scope; calls `helloService.hello({ options: { signal } })` via the per-tag class. |
| `examples/seashell-island/react-ui/src/api/generated/default/sdk.gen.ts` | 2026-08-22 19:30 | Deleted (regenerated by `generateTsClient`). |
| `examples/seashell-island/react-ui/src/api/generated/default/index.ts` | 2026-08-22 19:30 | Regenerated: re-exports `./services`. |
| `examples/seashell-island/react-ui/src/api/generated/default/types.gen.ts` | 2026-08-22 19:30 | Regenerated (new file). |
| `examples/seashell-island/react-ui/src/api/generated/default/services/seashell.gen.ts` | 2026-08-22 19:30 | Regenerated (new file). |
| `examples/seashell-island/react-ui/src/api/generated/default/services/hello.gen.ts` | 2026-08-22 19:30 | Regenerated (new file). |
| `examples/seashell-island/react-ui/src/api/generated/default/services/index.ts` | 2026-08-22 19:30 | Regenerated (new file). |
| `dev-log/pagination/pagination-class-per-tag-sdk-impl.md` | 2026-08-22 19:30 | This progress file. |
| `examples/seashell-island/react-ui/src/HelloPanel.tsx` | 2026-08-22 19:42 | Added `enabled: false` to the `useQuery` options so the SDK call only fires on button click, not on mount. Brief inline comment explains the why. |
| `dev-log/pagination/pagination-class-per-tag-sdk-impl.md` | 2026-08-22 19:42 | Appended this follow-up to the Summary section; added the new change-log row. |
| `examples/seashell-island/react-ui/src/HelloPanel.tsx` | 2026-08-22 19:45 | Switched from `useQuery({ enabled: false, refetch })` to `useMutation`. The `enabled: false` refetch path latched `isPending: true` on first mount under React 18 StrictMode and never resolved, leaving the button permanently disabled. `useMutation` is the idiomatic TanStack v5 pattern for user-triggered fetches; destructure and render block are unchanged. Docstring updated with the rationale. |
| `dev-log/pagination/pagination-class-per-tag-sdk-impl.md` | 2026-08-22 19:45 | Appended the second follow-up to the Summary section (now "Summary (continued 2)"); added the new change-log rows. Renamed the first follow-up heading from "Summary (continued)" to "Summary (continued 1)" for clarity. |

