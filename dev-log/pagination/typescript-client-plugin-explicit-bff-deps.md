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