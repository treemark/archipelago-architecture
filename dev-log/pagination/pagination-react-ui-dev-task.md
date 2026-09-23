# Session — `dev` Gradle task for the pagination example react-ui

## Summary

Adds a Gradle task (and a `pnpmDev` alias) to
`examples/seashell-island/react-ui` that starts the Vite dev
server, so the developer no longer has to `cd` into the
project directory and remember `pnpm run dev`. The task
mirrors the shape of the framework's existing `pnpmBuild`
task (same `ShellUtils.execute` + `resolvePnpmExec`
plumbing, same `dependsOn 'pnpmInstall'`) but is registered
at the example level rather than inside `ReactContainerPlugin`.

### Why example-local, not in the framework plugin?

Per `examples/README.md` §Conventions: examples MUST NOT
add new framework conventions. The user asked specifically
for "a gradle task for examples/seashell-island/react-ui," so
the task is scoped to that module. If this becomes a
pattern (every react-container wants a `dev` task), the
right move is to lift it into `ReactContainerPlugin` in a
follow-up session — flagged in "Recommended next steps"
below.

### Naming

- **`dev`** — primary name. Common npm/JS convention; shows
  up in `./gradlew tasks` under "Application tasks".
- **`pnpmDev`** — alias. Symmetric with the framework's
  `pnpmBuild` task so the dev/build pair is obvious. Both
  `./gradlew :examples:seashell-island:react-ui:dev` and
  `./gradlew :examples:seashell-island:react-ui:pnpmDev` work.

### Behaviour

- `dependsOn 'pnpmInstall'` — same as `pnpmBuild`. The
  dry-run chain is `dev → pnpmInstall → pnpmSetup →
  nodeSetup`.
- `doLast` calls
  `NpmGithubPackagesPublishPlugin.resolvePnpmExec(project)`
  (the canonical resolver used by `pnpmBuild` too — see
  `dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md` for
  why a bare `pnpm` on PATH doesn't work) and runs
  `ShellUtils.execute([pnpmExec, 'run', 'dev'], projectDir,
  …)`.
- `NpmGithubPackagesPublishPlugin.resolveToken(project)` is
  passed through as `GITHUB_TOKEN` (defensive; the dev
  server doesn't strictly need GitHub Packages auth, but
  the cross-island `@archipelago/*` link-deps in
  `node_modules` are workspace links not npm-fetched, so
  this is a no-op locally — same shape as `pnpmBuild`).
- **Long-running process.** Gradle blocks on the child
  until it exits; `vite` doesn't exit on its own, so the
  developer Ctrl-Cs in the terminal. The task description
  says "Long-running; Ctrl-C to stop." so the behaviour is
  discoverable from `./gradlew help --task dev`.

### Doc comment fix

`examples/seashell-island/react-ui/src/main.tsx` lines 14-17
referenced a non-existent `:pnpmRun --args dev` task. The
session replaced that reference with the new `dev` /
`pnpmDev` task names. No code change — comment-only.

### Session 2 — IntelliJ `.run.xml` run configuration

The follow-up turn added an IntelliJ run
configuration so the developer can launch the Vite dev
server from the IDE's run/debug dropdown without using
Gradle at all.

- **File**: `.run/PaginationReactUi.run.xml`. Sits
  alongside the existing
  `PaginationExampleApplication.run.xml` (the BFF's Java
  application config). Same naming style — PascalCase,
  no spaces, no underscores.
- **Type**: `js.build_tools.npm` — IntelliJ's standard
  "npm / pnpm / yarn" run configuration type. IntelliJ
  picks the project's configured package manager (pnpm,
  set up by `archipelago.react-container`'s node/pnpm
  config block) automatically; we don't hardcode it.
- **`package-json`** path uses IntelliJ's `$PROJECT_DIR$`
  macro, so the config works regardless of where the
  project is checked out.
- **`command value="run"` + `<script value="dev" />`** —
  the universal contract for "run `pnpm run dev` against
  this package.json." IntelliJ infers everything else.
- The file is checked in (the root `.gitignore` ignores
  `.idea/` but not `.run/`; the existing
  `PaginationExampleApplication.run.xml` is the proof
  that `.run/` is shared).

The `:dev` Gradle task and the `Pagination ReactUi` IDE
run config are complementary, not redundant. The Gradle
task is for CLI / CI / scripted invocation; the IDE run
config is for "I'm at my desk and want a play button."
The dev-log records both so the next person doesn't have
to rediscover which is which.

## Recommended next steps

- **Lift `dev` into `ReactContainerPlugin`** if a second
  react-container module asks for it (the convention
  belongs in the framework, per `examples/README.md`
  §Conventions). The migration is mechanical: take the
  same task body, drop it next to `pnpmBuild` in
  `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy`,
  delete the consumer-side copy, add a `dev-log/core/`
  entry. Not blocking — there is only one react-container
  module today (`examples/seashell-island/react-ui`; the atoll
  one is commented out in `settings.gradle`).
- **`examples/seashell-island/react-ui/README.md` doesn't exist.**
  The example relies on the parent `examples/seashell-island/README.md`
  for its documentation. If a per-module README is added,
  document the `dev` task there. Out of scope for this
  session.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/seashell-island/react-ui/build.gradle` | 2026-09-22 11:15 | Appended a `dev` task (group `application`, dependsOn `pnpmInstall`) and a `pnpmDev` alias. Reuses `NpmGithubPackagesPublishPlugin.resolvePnpmExec` and `ShellUtils.execute` — same plumbing as the framework's `pnpmBuild`. Verbose block comment explains the long-running semantics and how to run it. |
| `examples/seashell-island/react-ui/src/main.tsx` | 2026-09-22 11:15 | Replaced the doc-comment reference to the non-existent `:pnpmRun --args dev` task with the new `:dev` / `:pnpmDev` task names. Comment-only. |
| `dev-log/pagination/pagination-react-ui-dev-task.md` | 2026-09-22 11:15 | This file. Per-session dev-log per `AGENTS.md` §5. |
| `dev-log/pagination/README.md` | 2026-09-22 11:15 | Appended a one-line chronology entry. |
| `.run/PaginationReactUi.run.xml` | 2026-09-22 11:25 | New file. IntelliJ run configuration, type `js.build_tools.npm`, runs `pnpm run dev` against `examples/seashell-island/react-ui/package.json`. Sits next to the existing `PaginationExampleApplication.run.xml` (the BFF's Java config). Naming style matches — PascalCase, no spaces. |
