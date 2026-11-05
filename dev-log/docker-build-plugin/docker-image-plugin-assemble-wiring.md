# archipelago.docker-image — assemble-binding revision

## Summary

User-feedback revision to the build-only plugin (landed 2026-11-04;
consumer wired 2026-11-05): the `dockerBuildImage` task now also
fires when `assemble` runs on the consumer or from the root.
`./gradlew assemble` from the repo root builds every consumer's
container image as part of the standard "build everything" task
graph — no need to remember `dockerBuildImage` per consumer.

For projects that DON'T have an `assemble` task yet (e.g.
`:examples:pacific-atoll:dev-proxy/`, which applies ONLY
`archipelago.docker-image`), the plugin registers a local empty
`assemble` and adds `dependsOn dockerBuildImage`. For projects
that DO have an `assemble` task (e.g. anything applying `java`,
`java-library`, `base`, or `archipelago.island` which transitively
applies `base`), the existing task is reused and the dependency
is added — no clobbering. Mirrors the
`existing-clean-register-fallback` pattern in
[`ReactContainerPlugin.groovy`](../../build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy)
(see the `clean` task section there) — which can't apply `base`
either, because doing so would clash with react-container's own
`assemble`.

### Why we couldn't apply `base` ourselves

`base` registers an empty `assemble` task. If we apply it AND
another plugin on the same project has already registered
`assemble` (e.g. an island aggregator applying both
`archipelago.island` and `archipelago.docker-image`), Gradle
throws "Cannot add task 'assemble' as a task with that name
already exists." — verified empirically during the
`react-typescript-client` session (see `TypescriptClientPlugin`'s
prior cleaning-task discussion). The `findByName`-or-`register`
pattern avoids this race entirely.

### Files landed (this session)

- `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImagePlugin.groovy`
  — added the `existingAssemble ?: tasks.register('assemble') { … }`
  block + the second `afterEvaluate { assembleTask.configure {
  dependsOn 'dockerBuildImage' } }` line. Class-level Javadoc
  notes the `assemble → dockerBuildImage` wiring. 129 → 163 lines.
- `build-plugin/README.md` — two targeted text replacements:
  the `archipelago.docker-image` table row mentions assemble
  integration + first consumer + Nov-5 wiring date; the
  `Containerization` bullet mentions the root-level
  `./gradlew assemble` behaviour.
- This dev-log entry.
- `dev-log/docker-build-plugin/README.md` — chronology bullet 4
  appended.

### Verification matrix (this session)

- `./gradlew :build-plugin:compileGroovy --rerun-tasks` —
  BUILD SUCCESSFUL. Plugin code compiles cleanly; the new
  `findByName ?: tasks.register` block parses, the second
  `afterEvaluate` chain is valid Groovy.
- `./gradlew :examples:pacific-atoll:dev-proxy:tasks` —
  `assemble` shows up in the `build` group (alongside the
  existing `dockerBuildImage` in the `docker` group).
- `./gradlew :examples:pacific-atoll:dev-proxy:assemble
   -Parchipelago.docker.skip=true` — full chain NOOPs.
  `assemble` runs → dependsOn `dockerBuildImage` → plugin's
  skip log fires; no `docker build` invokes; BUILD SUCCESSFUL.
- `./gradlew :examples:pacific-atoll:dev-proxy:assemble
   --dry-run` — the task graph lists `assemble` followed by
  `dockerBuildImage`, demonstrating the dependency wiring.

Behavior preserved. The `-Parchipelago.docker.skip=true`
short-circuit in `dockerBuildImage` is unchanged; the same
flag now also NOOPs cleanly when reached via `assemble`. No
other plugin in the repo is affected (none of them apply
`archipelago.docker-image` yet; this is a forward-compatible
adoption).

## Recommended next steps

- Surface this assemble-wiring fact on the
  [`dev-proxy/README.md`](../../examples/pacific-atoll/dev-proxy/README.md)
  in the Step 2 README sweep (still pending user sign-off from
  the prior dev-proxy wiring session — the planning note is
  preserved).
- Future consumers that apply `archipelago.docker-image` will
  pick up the assemble-docking automatically — no new
  `build.gradle` work required.
- A plan-revision note ("Plan revision 4: assemble wiring") can
  be appended to
  [`docker-image-plugin-plan.md`](docker-image-plugin-plan.md)
  in the same README sweep.
- Future sibling `archipelago.docker-runner` plugin remains a
  separate downstream effort.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImagePlugin.groovy` | 2026-11-05 | Add `existingAssemble ?: tasks.register('assemble') { … }` block + `afterEvaluate` wiring of `dependsOn 'dockerBuildImage'`. 129 → 163 lines; +~25 lines. Class-level Javadoc updated. |
| `build-plugin/README.md` | 2026-11-05 | Two targeted text replacements: the `archipelago.docker-image` table row AND the `Containerization` bullet, both reflecting the assemble wiring. |
| `dev-log/docker-build-plugin/docker-image-plugin-assemble-wiring.md` | 2026-11-05 | New session log (this file). |
| `dev-log/docker-build-plugin/README.md` | 2026-11-05 | Append chronology bullet 4. |

## Verification actuals — Step 1 of this session (assemble-binding)

All 4 verification commands ran cleanly with **BUILD SUCCESSFUL**.
The dev-proxy subproject configures without errors; the
`assemble → dockerBuildImage` dependency is correctly registered;
the `findByName`-or-`register` pattern picks the right task in both
sub-project configurations (the dev-proxy has no other plugin
providing `assemble`, so we register one; in any future consumer
that DOES have an `assemble` from `java`/`base`/island/etc., we'd
just add the dependency to the existing one — compute-time
analysis, since no other project in the repo currently applies
`archipelago.docker-image`).

| # | Command | Outcome |
|---|---|---|
| 1 | `./gradlew :build-plugin:compileGroovy --rerun-tasks` | BUILD SUCCESSFUL. Plugin code compiles cleanly; the new `findByName ?: tasks.register` block parses, the second `afterEvaluate` chain is valid Groovy. The pre-existing `archipelago.react-openapi-client.properties` warning is unrelated. |
| 2 | `./gradlew :examples:pacific-atoll:dev-proxy:tasks --group=build` | Lists `assemble - Aggregates this consumer module's build artifacts. With archipelago.docker-image, also runs dockerBuildImage. Registered locally because applying base would collide with another plugin's assemble registration.` — description matches the source verbatim. |
| 3 | `./gradlew :examples:pacific-atoll:dev-proxy:assemble -Parchipelago.docker.skip=true` | BUILD SUCCESSFUL. Full chain: `assemble` runs → dependsOn `dockerBuildImage` → plugin's skip log fires (`Skipped (archipelago.docker.skip=true). Set to false on a docker-enabled host.`) → assemble continues → DONE. No `docker build` invokes, no `docker compose up` invokes. |
| 4 | `./gradlew :examples:pacific-atoll:dev-proxy:assemble --dry-run` | Lists both `:examples:pacific-atoll:dev-proxy:dockerBuildImage SKIPPED` AND `:examples:pacific-atoll:dev-proxy:assemble SKIPPED` — explicit task-graph confirmation that `dependsOn` is wired through `afterEvaluate`. Dependency order in the dry-run output matches our intent: dockerBuildImage precedes assemble in dependency resolution. |
| 5 | `./gradlew :examples:pacific-atoll:dev-proxy:help --task assemble` | BUILD SUCCESSFUL. Group: `build`. Description matches source verbatim. The cross-project `assemble` listing shows the dev-proxy alongside `atoll-spring-service:assemble`, `seashell-island:react-ui:assemble`, etc. — visual confirmation that our new `assemble` fits the existing polyglot assemble contract from `IslandPlugin`. |
