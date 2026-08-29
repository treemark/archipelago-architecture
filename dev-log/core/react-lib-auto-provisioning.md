# react-lib auto-provisioning on empty directories

## Summary

A `core:react:form:assemble` from the repo root failed with:

> A problem was found with the configuration of task ':core:react:form:pnpmInstall' (type 'PnpmInstallTask').
>   - In plugin 'com.github.node-gradle.node' type 'com.github.gradle.node.pnpm.task.PnpmInstallTask' property 'packageJsonFile' doesn't have a configured value.

Root cause: `core/react/form/build.gradle` declared `id 'archipelago.react-lib'`, but
the module's directory contained no `package.json` (and no `tsconfig.json` /
`src/index.ts`). The plugin chain applies `com.github.node-gradle.node`, which
registers a `PnpmInstallTask` that hard-requires a `package.json` in the
project directory. The same shape hit `core/react/pagination` and, historically,
`core/react` itself.

This session makes the convention plugins (`archipelago.react-lib` and
`archipelago.react-container`) auto-provision the minimum file structure
(`package.json` + `tsconfig.json` + `src/index.ts` + `.gitignore` addendum)
when applied to an empty/skeletal project directory. The behaviour is
idempotent, escape-hatchable, and tested end-to-end.

## What was done

### New helper: `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactScaffoldingSupport.groovy`

Single source of truth for "what a minimal react module looks like." Two
public surfaces:

- `provisionMinimalReactProject(Project project, String moduleType)` —
  called by the convention plugins. Detects an empty/skeletal project (no
  `package.json`, no `tsconfig.json`, no `src/index.ts`) and writes the
  minimum file set. Returns a list of files created (empty if the project
  is not empty). Idempotent.
- `writePackageJson(File modDir, String name, String moduleType, String version)`,
  `writeTsConfig(File modDir)`, `applyApiClientGitignore(File modDir)` —
  public helpers so `ScaffoldIslandPlugin` (or future code) can reuse the
  same file-shape code path.

Detection rule (deliberately conservative): if ANY of `package.json`,
`tsconfig.json`, or `src/index.ts` already exists, treat the project as
"developer-customised" and write nothing. Only when ALL three are missing
do we treat the project as "empty/skeletal."

Generated `package.json` shape matches `atoll-react-lib/package.json`
(the canonical reference in the repo), with two small differences:

- No `prebuild` / `generate:api` scripts. The empty core/react modules
  have no sibling BFF, and `ApiClientSupport.registerGenerateApiClientTask`
  already registers a no-op `generateApiClient` task when no BFF is found.
  The developer can add those scripts later when they wire a BFF.
- React/React-DOM are pinned to `^18.2.0` (NOT `workspace:*`). Per the
  2026-07-30 resolution in
  `dev-log/pnpm/pnpm-workspace-react-package-issue.md`, third-party runtime
  deps must be version-pinned.

### Wire-up in `ReactLibPlugin` and `ReactContainerPlugin`

Added a single call at the top of each `apply()`, right after
`PublishUtils.determineArtifactName` (which sets the project version and
artifact name that the scaffolder needs):

```groovy
ReactScaffoldingSupport.provisionMinimalReactProject(project, 'library')   // ReactLibPlugin
ReactScaffoldingSupport.provisionMinimalReactProject(project, 'container') // ReactContainerPlugin
```

The provisioner runs *before* the `project.node { }` block, so when the
node plugin configures the `pnpmInstall` task the `package.json` is already
in place.

### Escape hatch

Both convention plugins honour `-Parchipelago.react-lib.autoProvision=false`
(or `…react-container.autoProvision=false`). When disabled, the
provisioner emits a lifecycle warning and returns immediately — the
original "packageJsonFile doesn't have a configured value" error is
preserved, so the developer can see exactly what's missing.

## Verification

### `./gradlew :core:react:form:assemble --console=plain` — first run

```
> Configure project :core:react:form
Archipelago react-lib: auto-provisioned 3 files for empty project at
/Users/treemark/Development/git-repos/archipelago-architecture/core/react/form:
  - ..

> Configure project :core:react:pagination
Archipelago react-lib: auto-provisioned 3 files for empty project at
/Users/treemark/Development/git-repos/archipelago-architecture/core/react/pagination:
  - ..

> Task :core:react:form:generateApiClient
generateApiClient: no BFF project found for :core:react:form (looked for null); ...

> Task :core:react:form:pnpmInstall
Progress: resolved 6, reused 6, downloaded 0, added 6, done
dependencies:
+ react 18.3.1
+ react-dom 18.3.1
devDependencies:
+ typescript 5.9.3

> Task :core:react:form:pnpmBuild
$ tsc
> Task :core:react:form:buildReactLib
Building React library: archipelago-architecture-core-react-form
> Task :core:react:form:assemble
BUILD SUCCESSFUL in 15s
```

### `./gradlew :core:react:pagination:assemble --console=plain`

```
$ tsc
> Task :core:react:pagination:buildReactLib
Building React library: archipelago-architecture-core-react-pagination
> Task :core:react:pagination:assemble
BUILD SUCCESSFUL in 7s
```

### Re-run (after files exist)

`./gradlew :core:react:form:assemble :core:react:pagination:assemble` →
`BUILD SUCCESSFUL in 21s, 16 actionable tasks: 14 executed, 2 up-to-date`.
The auto-provisioner returns 0 files (no-op when files exist) and the
log doesn't emit the "auto-provisioned" message on subsequent runs.
`pnpmInstall` shows "Already up to date" using the cached lockfile +
`node_modules/`.

### Escape hatch verification

`./gradlew :core:react:form:assemble -Parchipelago.react-lib.autoProvision=false`
after temporarily moving the auto-provisioned files out:

```
* What went wrong:
A problem was found with the configuration of task ':core:react:form:pnpmInstall'
  (type 'PnpmInstallTask').
  - In plugin 'com.github.node-gradle.node' type 'com.github.gradle.node.pnpm.task.PnpmInstallTask'
    property 'packageJsonFile' doesn't have a configured value.
```

This is the **exact original error** from the user's report. Proves the
auto-provisioner is the thing that fixed the bug, and the escape hatch
cleanly reverts to the original behaviour for debugging.

### atoll-react-lib

The fully-scaffolded `atoll/atoll-react-lib` consumer (which already has
`package.json`, `tsconfig.json`, `src/index.ts`) is unaffected by this
change — the provisioner is a no-op when any of the three files exists.
This module is currently commented out in `settings.gradle` (lines 35–41),
so it could not be exercised in this session's `assemble` run, but the
code path is the same as `core/react/form` after auto-provisioning.

## Why this approach

- **Convention over configuration** — the user's task was "detect if it's
  been applied to an empty directory and automatically provision the
  minimal file structure for a successful 'assemble'." Auto-provisioning
  the missing files is the most direct fix; the alternative (mandatory
  hand-scaffolding) would have left three modules unbuildable until the
  developer manually copied templates into each.
- **Idempotency** — never overwrite a developer-supplied file. If the
  project already has any of the three files, the plugin is a no-op.
  This means the same plugin works for fresh empty modules *and* for
  hand-scaffolded ones (atoll-react-lib) without any consumer-side
  configuration.
- **Escape hatch** — `-Parchipelago.react-lib.autoProvision=false` is a
  single Gradle property that disables the provisioner for debugging.
  The original hard-failure behaviour is preserved, so the developer
  can still see "packageJsonFile doesn't have a configured value" if
  they want to.

## Decisions / trade-offs

- **Package.json shape follows atoll-react-lib, not the scaffolder's
  template.** The auto-provisioner is its own code path; the existing
  `ScaffoldIslandPlugin.scaffoldReactLib` continues to produce a
  *richer* package.json (with `prebuild` / `generate:api` scripts and
  the legacy `workspace:*` React pins that the 2026-07-30 dev-log
  marked as deprecated). Aligning the two is a separate, larger refactor
  that the dev-log records as a recommended next step.
- **`tsc` with emit, not `tsc --noEmit` (option A from the plan).**
  Discussed with the user before implementing. Option A produces a
  real `dist/` artifact so the auto-provisioned module is consumable
  from day one and matches the atoll-react-lib reference. Option B
  (`tsc --noEmit`, typecheck only) would have matched `core/react`'s
  parent module but would have left form/pagination inconsistent with
  the rest of the archipelago react modules.
- **No prebuild / generate:api scripts in the auto-provisioned
  package.json.** These scripts assume a sibling BFF exists. The empty
  `core/react/form` and `core/react/pagination` modules have no BFF,
  and `ApiClientSupport.registerGenerateApiClientTask` already
  registers a no-op warning task when no BFF is found. The developer
  can add the scripts themselves when they wire a BFF later, using
  `atoll-react-lib/package.json` as the reference.

## Recommended next steps

- **Align `ScaffoldIslandPlugin` with the new shared helper.** The
  scaffolder's `writePackageJson` and `writeTsConfig` methods (and
  `applyApiClientGitignore`) duplicate logic that's now in
  `ReactScaffoldingSupport`. Refactoring the scaffolder to delegate
  to the new helper would (a) eliminate duplication, (b) bring the
  scaffolder's `package.json` output in line with the atoll-react-lib
  reference (no more `workspace:*` React pins), and (c) make the
  scaffolder and the auto-provisioner produce byte-identical files.
  This is a behaviour change for `scaffoldIsland` (its output gets
  upgraded to the modern atoll shape), so it should be a separate
  planned session with the user.
- **Add a `ProjectBuilder` smoke test for `ReactScaffoldingSupport`.**
  Following the pattern in
  `atoll-open-questions.md` and the latent-bug history in
  `dev-log/atoll/atoll-scaffolding.md`, a test that creates a temp dir, runs
  the provisioner, asserts the expected files exist with the expected
  contents, and re-runs to assert idempotency, would lock the behaviour
  in. The existing test suite
  (`build-plugin/src/test/groovy/com/archipelago/plugins/`) covers
  `GitSupport`, `PublishUtils`, and the Maven publish plugin, but not
  the react plugins. A test for the provisioner is a sensible follow-up.
- **Auto-provision the `prebuild` / `generate:api` scripts when a BFF
  sibling is detected.** A future enhancement: at provision time, check
  `ApiClientSupport.deriveBffProjectName(project)` and if a BFF is
  found, add the `prebuild` / `generate:api` scripts to the
  auto-provisioned `package.json`. Today the developer has to add those
  scripts manually when they wire a BFF. With this enhancement the
  provisioner would produce a complete react-lib consumer out-of-the-box.
- **Document the auto-provisioner in the build-plugin README's plugin
  table.** The "What These Plugins Standardize" section already lists
  what `archipelago.react-lib` does; a row about auto-provisioning
  would surface this for new users. Small, low-risk edit.

## Files written / modified this session

- `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactScaffoldingSupport.groovy` (new, ~10 KB)
- `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy` (added auto-provisioner call)
- `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` (added auto-provisioner call)
- `core/react/form/package.json` (auto-provisioned, 480 bytes)
- `core/react/form/tsconfig.json` (auto-provisioned, 498 bytes)
- `core/react/form/src/index.ts` (auto-provisioned, 173 bytes)
- `core/react/form/pnpm-lock.yaml` (generated by `pnpm install`)
- `core/react/pagination/package.json` (auto-provisioned, 486 bytes)
- `core/react/pagination/tsconfig.json` (auto-provisioned, 498 bytes)
- `core/react/pagination/src/index.ts` (auto-provisioned, 179 bytes)
- `core/react/pagination/pnpm-lock.yaml` (generated by `pnpm install`)
- `dev-log/core/react-lib-auto-provisioning.md` (this file)

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactScaffoldingSupport.groovy` | 2026-08-06 10:38 | New: shared helper with `provisionMinimalReactProject` + the three file-writer public methods + private builders. Escape-hatch via `-Parchipelago.react-lib.autoProvision=false`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy` | 2026-08-06 10:39 | Added `ReactScaffoldingSupport.provisionMinimalReactProject(project, 'library')` call at the top of `apply()`, right after `PublishUtils.determineArtifactName`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` | 2026-08-06 10:39 | Same wiring as ReactLibPlugin, with `'container'` module type. |
| `core/react/form/package.json` | 2026-08-06 10:40 | Auto-provisioned by the plugin on first `assemble`. `name: archipelago-architecture-core-react-form`, `version: 0.0.1-main-SNAPSHOT`, `build: tsc`, React 18.2.0 pinned. |
| `core/react/form/tsconfig.json` | 2026-08-06 10:40 | Auto-provisioned. Identical to atoll-react-lib/tsconfig.json (ES2022, react-jsx, strict). |
| `core/react/form/src/index.ts` | 2026-08-06 10:40 | Auto-provisioned. Single `export {};` placeholder. |
| `core/react/form/pnpm-lock.yaml` | 2026-08-06 10:40 | Generated by `pnpm install`. Resolves react 18.3.1, react-dom 18.3.1, typescript 5.9.3. |
| `core/react/pagination/package.json` | 2026-08-06 10:40 | Auto-provisioned. `name: archipelago-architecture-core-react-pagination`. |
| `core/react/pagination/tsconfig.json` | 2026-08-06 10:40 | Auto-provisioned. Same as form. |
| `core/react/pagination/src/index.ts` | 2026-08-06 10:40 | Auto-provisioned. |
| `core/react/pagination/pnpm-lock.yaml` | 2026-08-06 10:40 | Generated by `pnpm install`. |
| `dev-log/core/react-lib-auto-provisioning.md` | 2026-08-06 10:43 | This file. Documents the new helper, the trigger conditions, the escape hatch, the verification runs, and recommended next steps (scaffolder refactor, ProjectBuilder test, BFF-aware prebuild script). |
