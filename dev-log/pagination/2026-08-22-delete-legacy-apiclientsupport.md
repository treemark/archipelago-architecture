# Session 4 — delete dead `ApiClientSupport.registerGenerateApiClientTask` path

## Summary

2026-08-22 EDT — Act-mode cleanup. Removes the legacy
`pnpm run generate:api` task registration that was the root cause of
`./gradlew assemble` failing after Session 3b's Java + Velocity
generator landed.

**Root cause** (recap from the plan-mode diagnosis): Session 3b
(`dev-log/pagination/pagination-java-velocity-generator.md`) replaced
`@hey-api/openapi-ts` with `archipelago.react-typescript-client` (a
JVM-side Velocity generator). The new plugin is opt-in and runs
entirely in the Gradle JVM — no pnpm, no Node process. But
`archipelago.react-container` and `archipelago.react-lib` continued
to unconditionally call `ApiClientSupport.registerGenerateApiClientTask`,
which shells out to `pnpm run generate:api` in its `doLast`. Session
3b removed the `generate:api` npm script from
`examples/seashell-island/react-ui/package.json` (no Hey API devDeps to
drive it anymore), so the legacy task exited 1, and the dependency
chain `assemble` → `buildReact` → `pnpmBuild` → `generateApiClient`
→ `pnpm run generate:api` failed end-to-end. The failure was latent
in Session 3b's verification (which only ran `:build-plugin:build`
and `:generateTsClient`, not `:assemble`) and surfaced when the
user ran the polyglot `./gradlew assemble` from the repo root.

### What this session changes

- `ApiClientSupport` shrinks from a 248-line helper to a small
  BFF-discovery helper. The two methods
  (`registerGenerateApiClientTask`, `ensureApiClientGitignore`) and
  the `resolvePnpmExec` helper (already duplicated in
  `NpmGithubPackagesPublishPlugin`; see
  `dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md` line 484) are
  deleted. The dead constants `GITIGNORE_MARKER` and
  `DEFAULT_SPEC_REL_PATH` go with them. `deriveBffProjectName` and
  `deriveBffSpecFile` stay — `TypescriptClientSupport.configure`
  and `OpenApiClientSupport.configure` both import them.
- `ReactContainerPlugin` and `ReactLibPlugin` no longer wire the
  legacy `generateApiClient` task. The `pnpmBuild.dependsOn
  'generateApiClient'` edge is replaced with a conditional edge:
  if the consumer also applies
  `archipelago.react-typescript-client`, `pnpmBuild` depends on
  `generateTsClient` instead; otherwise the dependency is dropped
  entirely. This keeps atoll-style consumers (commented out of
  `settings.gradle` today but still a real possibility for
  downstream repos) safe.
- `documentation/architecture/archipelago-frontend-architecture.md`
  line 307 (`dependsOn("generateApiClient")` in an Nx example) is
  updated to `dependsOn("generateTsClient")` to match the new
  plugin's task name.

### What this session does NOT change

- `ApiClientSupport.deriveBffProjectName` and
  `ApiClientSupport.deriveBffSpecFile` — both still imported by
  `TypescriptClientSupport` and `OpenApiClientSupport`. A future
  refactor could move them to a new `BffSpecResolution.groovy`
  shared helper (the dev-log has previously noted "a future
  refactor could move this helper to a shared location" — see
  `dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md` line 484). That
  move is out of scope for this session.
- `archipelago.react-openapi-client` (the opt-in Hey API plugin,
  `OpenApiClientPlugin` / `OpenApiClientSupport`). This is its
  own follow-up per Session 3b's "out of scope" list (lines 74-76
  of `dev-log/pagination/pagination-java-velocity-generator.md`).
- `core/react/pagination`, `core/react/form`, the MUI X DataGrid
  consumer page, the atoll consumers — all out of scope and
  already excluded per Session 3b.

## Verification (target)

- `./gradlew :build-plugin:test` — 100% green (no test changes
  needed; the existing `OpenApiClientSupportTest` and the new
  `typescript/` test suite both still pass because the
  `deriveBffSpecFile` helper is unchanged).
- `./gradlew :examples:seashell-island:react-ui:assemble` — green (the
  failing chain now goes `assemble` → `buildReact` → `pnpmBuild`
  → `generateTsClient` → in-JVM Velocity render, no pnpm).
- `./gradlew assemble` from the repo root — green (the actual
  failure mode the user reported).
- `./gradlew :examples:seashell-island:react-ui:tasks --all` — confirms
  the legacy `generateApiClient` task is no longer registered
  for the react-ui module.

## Recommended next steps

- **Consolidate the BFF discovery helper** into a new
  `BffSpecResolution.groovy` shared helper. The two callers
  (`TypescriptClientSupport` and `OpenApiClientSupport`) would
  import the new helper, and `ApiClientSupport` can shrink to a
  0-line file (deletable in the same commit). This is the next
  cleanup in the same vein.
- **Delete `archipelago.react-openapi-client`** once the
  pagination example proves out the new plugin in CI (Session 3b
  deferred this).
- **Add a top-level `./gradlew assemble` integration smoke** to
  CI. The latent-bug pattern (Session 3b verified
  `:build-plugin:build` but not `:assemble`) keeps recurring.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/pagination/2026-08-22-delete-legacy-apiclientsupport.md` | 2026-08-22 | New file. Session 4 plan + record. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ApiClientSupport.groovy` | 2026-08-22 | Removed `registerGenerateApiClientTask`, `ensureApiClientGitignore`, `resolvePnpmExec`, `GITIGNORE_MARKER`, `DEFAULT_SPEC_REL_PATH`. Kept `deriveBffProjectName` + `deriveBffSpecFile`. Imports trimmed. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` | 2026-08-22 | Removed `ApiClientSupport` call sites. `pnpmBuild.dependsOn 'generateApiClient'` swapped to a conditional `'generateTsClient'` edge. Javadoc updated. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy` | 2026-08-22 | Same `pnpmBuild.dependsOn` swap as the container plugin. Javadoc updated. |
| `documentation/architecture/archipelago-frontend-architecture.md` | 2026-08-22 | Line 307: `dependsOn("generateApiClient")` → `dependsOn("generateTsClient")`. |

