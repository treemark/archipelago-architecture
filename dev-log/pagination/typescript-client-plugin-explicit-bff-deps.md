# `archipelago.react-typescript-client` — explicit BFF deps + drop implicit auto-spec (2026-10-07)

## Status

**In progress.** Session was prompted by the seashell-island
react-ui `pnpmBuild` regression discovered after Session 2
(`dev-log/atoll/atoll-seashell-island-rename-plan.md`):
the consumer was rebuilding against an incomplete generated
SDK because the upstream BFF's `generateOpenApi` task was
never wired into `generateTsClient`'s dependency graph on a
fresh checkout.

## Summary

Two related changes land together because they fix the same
bug at two layers:

1. **Plugin contract: explicit per-spec producer.** A
   `tsClient { specs { spec('name') { specFile = ...,
   producerProject = '...', producerTask = '...' } } }`
   entry now declares its upstream Gradle producer
   explicitly. The plugin auto-wires
   `generateTsClient.dependsOn '<producerProject>:<producerTask>'`.
   A spec entry with no `producerProject` is treated as a
   static file (e.g. a manually-authored external spec) —
   no Gradle edge, but the `inputs.file(specFile)` wiring
   still captures it for UP-TO-DATE checks.
2. **Plugin contract: implicit auto-spec synthesis dropped.**
   The previous behaviour of synthesising a default spec
   entry from a sibling BFF when no `specs { }` block was
   declared is gone. Consumers must declare every spec
   they consume explicitly. This is a breaking change for
   the implicit case; the only in-tree consumer today
   (seashell-island) is migrated in this session.

The consumer-isolation principle is unaffected: the
plugin-level change is in `build-plugin/`, not in a
`core/` library.

The legacy `OpenApiClientExtension` /
`OpenApiClientSupport` / `OpenApiClientPlugin` /
`OpenApiClientConfig` Groovy classes — vestigial since
the 2026-08-22 cleanup session that removed
`registerGenerateApiClientTask` — are deleted in this
session. They were never wired into any in-tree consumer
after the swap to `archipelago.react-typescript-client`.

Two follow-up tweaks land in this session because they
are the same plugin's responsibility for end-to-end
consumer ergonomics (the BFF-deps wiring without the
.gitignore / clean glue would leave every consumer's
working tree dirtied on first build, and without the
`clean` integration the spec-change dev workflow would
have to manually wipe the output dir between runs):

3. **Plugin contract: auto-managed `.gitignore`.** The
   plugin now idempotently patches the consumer's
   `.gitignore` so the generated SDK tree is ignored by
   default while a `.gitkeep` placeholder remains
   tracked. The patch is a single block keyed by a
   sentinel comment (`# archipelago.react-typescript-client
   — auto-managed`); re-runs detect the sentinel and
   no-op. A pre-existing consumer-authored rule for the
   same output dir is preserved — only the sentinel is
   appended beside it, so the next run short-circuits on
   rule (1) of the idempotency contract (B1 in the plan
   notes). Consumers with no `.gitignore` get only a
   `.gitkeep` placeholder created; the plugin never
   auto-creates a `.gitignore`, treating its absence as
   opt-out. The wipe + placeholder logic lives in
   `TypescriptClientSupport.wipeOutputDir(File)` so tests
   can exercise the semantics directly (avoiding
   `Task.execute()`, which is not part of the public
   Gradle API in recent versions).

4. **Plugin contract: `clean` task + `cleanTsClient`
   delegate.** The plugin registers a `cleanTsClient` task
   that wipes the output dir and re-creates the `.gitkeep`.
   It also ensures a `clean` task exists on the consumer
   project (the conventional name the root `./gradlew clean`
   aggregator picks up): if `BasePlugin` is already on the
   project, the existing `clean` is reused and made to
   depend on `cleanTsClient`; if no `clean` task exists (the
   typical case — `archipelago.react-container` registers
   its own `assemble` without transitively applying `base`),
   the plugin registers its own `clean` task that mirrors
   the conventional `BasePlugin.clean` behaviour (`dependsOn
   'cleanTsClient'` + `doLast { project.delete(project.buildDir) }`).
   The plugin does NOT apply `base` itself — doing so would
   collide with `react-container`'s pre-existing `assemble`
   task registration (`LifecycleBasePlugin` throws "Cannot add
   task 'assemble' as a task with that name already exists.").
   This decision was forced by a real bug surfaced by a
   `seashell-island/react-ui` user run: the original
   implementation only registered `cleanTsClient` and
   conditionally wired `clean.dependsOn 'cleanTsClient'`
   when a pre-existing `clean` was found, which works for
   direct invocation (`./gradlew
   :examples:seashell-island:react-ui:clean`) but leaves
   the root `./gradlew clean` aggregator unable to find the
   task (the `react-ui` project never had `BasePlugin`
   applied — `archipelago.react-container` does not pull it
   in transitively — so no `clean` task was ever registered
   there). The fix: register the `clean` task ourselves.
   Initial design considered applying `base`; rejected because
   `LifecycleBasePlugin`'s `assemble` registration collides
   with `archipelago.react-container`'s.

Both tweaks are non-invasive for in-tree consumers
(seashell-island today; pacific-atoll later) because the
idempotency contract means the first `./gradlew` run on a
fresh checkout patches `.gitignore` once, leaves the
manual rule intact, and from then on is invisible.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/pagination/typescript-client-plugin-explicit-bff-deps.md` | 2026-10-07 10:23 | New session-of-record. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientExtension.groovy` | 2026-10-07 10:30 | Added `producerProject` + `producerTaskName` fields to `SpecEntry`; updated Javadoc with the explicit-deps and external-source DSL examples. `producerTaskName` (not `producerTask`) so the Groovy DSL doesn't try to auto-cast a String to a Gradle `Task`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientSupport.groovy` | 2026-10-07 10:35 | Dropped the implicit auto-spec synthesis branch (the chicken-and-egg bug). Removed unused `ApiClientSupport` import. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientPlugin.groovy` | 2026-10-07 10:38 | Replaced the convention-derived `dependsOn` block with an explicit `cfg.specs.each { specEntry -> producer = rootProject.findProject(specEntry.producerProject); dependsOn producer.tasks.findByName(specEntry.producerTaskName) }` loop. Removed unused `ApiClientSupport` import. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientSupport.groovy` | 2026-10-07 10:42 | Deleted (legacy). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientPlugin.groovy` | 2026-10-07 10:42 | Deleted (legacy). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientConfig.groovy` | 2026-10-07 10:42 | Deleted (legacy). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientExtension.groovy` | 2026-10-07 10:42 | Deleted (legacy). |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/OpenApiClientSupportTest.groovy` | 2026-10-07 10:42 | Deleted (legacy). |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/TypescriptClientSupportTest.groovy` | 2026-10-07 10:55 | Restructured (the prior file had a malformed heredoc). 11 tests now: existing 8 updated for explicit-deps semantics; new `configureExplicitSpecsArePassedThrough` + `configureExternalSpecWithoutProducerIsPassedThrough` + `configureMultiSpecPassesAllThroughInOrder`. `configureDefaultsAreApplied` uses `getCanonicalFile()` for the macOS `/var` ↔ `/private/var` path comparison. `@Rule` made `public` (was `final` only). |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/TypescriptClientPluginTest.groovy` | 2026-10-07 11:00 | New. 3 ProjectBuilder-based tests for the explicit `dependsOn` wiring: `generateTsClientDependsOnProducerTask`, `generateTsClientHasNoDependsOnForExternalSpec`, `generateTsClientAcceptsMultipleProducerSpecs`. |
| `examples/seashell-island/react-ui/build.gradle` | 2026-10-07 11:05 | Replaced implicit `tsClient { mode = ... }` with explicit `tsClient { specs { spec('default') { specFile = file(...); producerProject = ':examples:seashell-island:spring-service'; producerTaskName = 'generateOpenApi' } }; mode = ... }`. |
| `documentation/architecture/archipelago-frontend-architecture.md` | 2026-10-07 11:20 | §"Per-Island Task Pattern": replaced the implicit-auto-spec code example + description with the explicit-deps shape; documented the `producerProject` + `producerTaskName` per-spec `dependsOn` wiring + the multi-BFF / external-source cases. Cross-references the session dev-log. |
| `dev-log/pagination/README.md` | 2026-10-07 11:25 | Added one-liner entry for `typescript-client-plugin-explicit-bff-deps.md`. |
| `dev-log/atoll/README.md` | 2026-10-07 11:25 | Cross-reference from `atoll-seashell-island-rename-plan.md` to the new dev-log. |
| `dev-log/atoll/atoll-seashell-island-rename-plan.md` | 2026-10-07 11:30 | §"Summary (as executed)": corrected the false "regenerated the React UI client" claim; added the partial-regeneration caveat and the cross-reference to this session. §"Known issues inherited from `main`": corrected the "transient TS2307" framing; the TS2307 errors were the constant state on a fresh checkout, fully fixed by this session. Added a change-log row for the re-regenerated SDK. |
| `examples/seashell-island/react-ui/src/api/generated/default/*` | 2026-10-07 10:46 | Re-generated from the BFF spec. The full 5-file tree now lands from the first `./gradlew assemble`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientSupport.groovy` | 2026-10-07 12:05 | Added `GITIGNORE_MARKER` + `GITIGNORE_HEADER` constants, `ensureGitignore(Project, File)` static helper (B1 idempotency: sentinel short-circuit, rule-already-present sentinel-only append, full-block append otherwise), `ensureGitkeep(File)` private helper, `wipeOutputDir(File)` static helper (used by `cleanTsClient`'s doLast + by tests), `computeRelPath(File, File)` private helper. New `java.io.IOException` import. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientPlugin.groovy` | 2026-10-07 12:05 | Registered `cleanTsClient` task eagerly (group `'build'`). In `afterEvaluate` (gated on `cfg.specs` non-empty): call `TypescriptClientSupport.ensureGitignore(project, cfg.outputDir)`; configure `cleanTask.dependsOn 'cleanTsClient'` only when the stock `clean` task exists (the plugin does NOT apply `base` — it would collide with the Java plugin chain's pre-existing `assemble` task registration); configure `cleanTsClient`'s `doLast` to delegate to `TypescriptClientSupport.wipeOutputDir(cfg.outputDir)`. Class-level Javadoc updated to document the new `.gitignore` and `clean` behaviour. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientPlugin.groovy` | 2026-10-07 12:25 | Bug from the 12:05 change: the root `./gradlew clean` aggregator never picked up `:examples:seashell-island:react-ui` because `archipelago.react-container` does NOT transitively apply `BasePlugin`, so no `clean` task was ever registered on the `react-ui` project. The original 12:05 design only wired `clean.dependsOn 'cleanTsClient'` when a pre-existing `clean` was found — correct for direct invocation, broken for the root aggregator. **Fix**: the plugin now always registers a `clean` task itself (gated on `BasePlugin` not already having done so), mirroring `BasePlugin.clean`'s `doLast { project.delete(project.buildDir) }` behaviour so `./gradlew clean` from the root cleans both the build output AND the generated SDK in one pass. `cleanTsClient` remains as a more-specific delegate for direct invocation. Class-level Javadoc updated with the two-case design. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/TypescriptClientSupportTest.groovy` | 2026-10-07 12:05 | Added four tests covering `ensureGitignore`. `ensureGitignoreAppendsWhenAbsent` (no `.gitignore` present — helper creates `.gitkeep` only). `ensureGitignoreAppendsBlockWhenPresentWithoutSentinel` (consumer has a `.gitignore` without the rule — full block appended, existing rules preserved). `ensureGitignoreIsIdempotent` (two runs of the helper produce identical `.gitignore` text). `ensureGitignorePreservesExistingRule` (B1: consumer has the rule — sentinel appended, rule itself NOT duplicated). Avoids GString-in-`assertEquals`-message gotcha via `String.valueOf` workaround (GStrings containing `}` confuse the Groovy parser when inlined in `assertEquals` arg lists). |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/TypescriptClientPluginTest.groovy` | 2026-10-07 12:05 | Added three tests covering `cleanTsClient`. `cleanTaskDependsOnCleanTsClient` (applies `base` first to mirror the real consumer wiring, then asserts `clean.dependsOn` contains `cleanTsClient`). `cleanTsClientDeletesOutputDirContents` (pre-populates a stale SDK, invokes `TypescriptClientSupport.wipeOutputDir` directly, asserts stale file gone + `.gitkeep` re-created). `cleanTsClientIsAlwaysRunnableWhenNoBaseRegistered` (standalone consumer — `clean` not registered, `cleanTsClient` IS registered and its wipe semantics work). |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/TypescriptClientPluginTest.groovy` | 2026-10-07 12:25 | Replaced `cleanTsClientIsAlwaysRunnableWhenNoBaseRegistered` (no longer valid — the plugin now always registers `clean` for the typical consumer). New: `cleanTaskAlsoDeletesBuildDir` (pre-creates a marker file inside `project.buildDir`, invokes `cleanTask.actions.each { it.execute(cleanTask) }` to run the `doLast` body, asserts the marker + the build dir are gone). New: `cleanReusesBasePluginCleanWhenPresent` (applies `base` first, then verifies the existing `clean` task is reused and only the `cleanTsClient` dependency is added — the plugin does not try to re-register `clean` and does not double the `project.delete(project.buildDir)`). Also dropped the now-unneeded `consumer.pluginManager.apply('base')` calls from `cleanTaskDependsOnCleanTsClient` + `cleanTsClientDeletesOutputDirContents`. |
| `documentation/architecture/archipelago-frontend-architecture.md` | 2026-10-07 12:05 | §"Per-Island Task Pattern": appended a paragraph documenting the `cleanTsClient` + `clean.dependsOn` wiring (including the rationale for not applying `base` ourselves) and a second paragraph documenting the auto-managed `.gitignore` addendum with a link to the `ensureGitignore` source for the full B1 idempotency contract. |