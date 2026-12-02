# archipelago.docker-image plugin — implementation session

## Summary

Implementation of the three Groovy files + plugin registration + README updates called out in
[`docker-image-plugin-plan.md`](docker-image-plugin-plan.md) §"Planned Changes". Plugin code
compiles cleanly; the `java-gradle-plugin` auto-generated descriptor is in the released jar.
**No consumer (dev-proxy) wiring landed** — that is the next step in the same logical task.
Per AGENTS.md §"Stop ask the user when unexpected issues arise" I'm stopping here and asking
for confirmation before wiring the dev-proxy.

### Files landed

- `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImageExtension.groovy`
  (62 lines) — DSL POJO with sensible defaults; user-facing fields documented inline.
- `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImageSupport.groovy`
  (106 lines) — `isDockerAvailable()` + `imageExistsLocally()` use `ProcessBuilder` directly
  for exit-code-as-data paths; `ShellUtils.execute` is reused for build/run paths that should
  throw on non-zero. Three pure command composers (`composeBuildCommand`,
  `composeRunCommand`, `composeRemoveCommand`).
- `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImagePlugin.groovy`
  (211 lines) — populates defaults from `PublishUtils.determineDockerImageName(project,
  'local')` + `project.version` + rootProject name; four tasks; honours
  `-Parchipelago.docker.skip=true`.
- `build-plugin/build.gradle` — added `dockerImagePlugin { … }` registration in the
  `gradlePlugin { plugins { … } }` block (between `scaffoldIslandPlugin` and the publish
  plugins).
- `build-plugin/README.md` — added a row to the type-plugins table + one bullet under
  "What These Plugins Standardize".

### Plan revision

The plan described `META-INF/gradle-plugins/archipelago.docker-image.properties` as a
**hand-written** file. Reconfirmed during implementation that `java-gradle-plugin` (already
in `build-plugin/build.gradle` line 5) **auto-generates** this file from the
`gradlePlugin { plugins { … } }` block at `jar`-time; a hand-written file would have
**conflicted** ("Duplicate specification of plugin descriptor for …"). An annotation in
§"Planned Changes" of the plan reflects this; **no file landed under `src/main/resources/META-INF/…`**.

### Verification

`./gradlew :build-plugin:compileGroovy --rerun-tasks --no-daemon --console=plain` ran clean:

```
> Task :build-plugin:compileJava
> Task :build-plugin:compileGroovy
> Task :build-plugin:pluginDescriptors
> Task :build-plugin:processResources
> Task :build-plugin:classes
> Task :build-plugin:jar

:jar: A valid plugin descriptor was found for archipelago.react-openapi-client.properties but the implementation class com.archipelago.plugins.react.OpenApiClientPlugin was not found in the jar.

BUILD SUCCESSFUL in 14s
```

The pre-existing `:react-openapi-client` warning predates this change and is unrelated to the
new plugin.

The jar (`build-plugin/build/libs/build-plugin.jar`, Nov 4 19:39) contains:

- `com/archipelago/plugins/dockerimage/{DockerImagePlugin, DockerImageExtension,
  DockerImageSupport}.class` + 14 Groovy closure-companion classes (auto-emitted).
- `META-INF/gradle-plugins/archipelago.docker-image.properties` with the expected
  `implementation-class=com.archipelago.plugins.dockerimage.DockerImagePlugin` (verified by
  `unzip -p …`).

Without `--rerun-tasks`, the task reports UP-TO-DATE because the incremental cache already
has the new classes; the jar timestamp (Nov 4 19:39) confirms it was rebuilt this session.
## Markdown reviewed

Per AGENTS.md §1 read-before-edit, every file in the directory chains leading up to the
modified files:

- `/` — `README.md`, `AGENTS.md`
- `build-plugin/` — `README.md`, `build.gradle`
- `dev-log/docker-build-plugin/` — `README.md`, `docker-image-plugin-plan.md`

## Constraints extracted (reaffirmed from the plan)

- Plugin does NOT duplicate `PublishUtils.determineDockerImageName`; calls through. ✓
- Plugin does NOT hardcode docker paths; honours `-Parchipelago.docker.skip=true`. ✓
- Bind-mount paths come from the consumer; plugin absolutises via `File.absolutePath()`. ✓
- Plugin defines no cross-cutting type; lives only at `build-plugin/.../dockerimage/`. ✓

## READMEs scanned

- `/` — `README.md` (full), `AGENTS.md` (full)
- `build-plugin/` — `README.md` (full), `build.gradle` (full)
- `dev-log/` — `README.md` (full)
- `dev-log/docker-build-plugin/` — `README.md` (full), `docker-image-plugin-plan.md` (full)
- `build-plugin/src/main/groovy/com/archipelago/plugins/publish/PublishUtils.groovy` §
  `determineDockerImageName` (lines 126-129 read)

No tool output above 100,000 chars; no truncation.

## Planned Changes deferred

The dev-proxy wiring per `docker-image-plugin-plan.md` §"New files — examples/pacific-atoll/dev-proxy/"
is NOT in this session:

- `examples/pacific-atoll/dev-proxy/Dockerfile`
- `examples/pacific-atoll/dev-proxy/build.gradle`
- `examples/pacific-atoll/dev-proxy/.gitignore` defensive addendum
- `examples/pacific-atoll/dev-proxy/README.md` bring-up rewrite + "No-Docker local override" subsection
- `include("examples:pacific-atoll:dev-proxy")` in root `settings.gradle`
- Cross-link bullet in `examples/pacific-atoll/README.md` + `atoll-react-ui/README.md`
- `build-plugin/src/test/groovy/com/archipelago/plugins/dockerimage/DockerImagePluginTest.groovy`

Stopping here per AGENTS.md §"stop and update the dev-log between each step and then ask
for user feedback".

## Recommended next steps

- `examples/pacific-atoll/dev-proxy/` consumer wiring. Apply `archipelago.docker-image`
  to it (per the plan). The build.gradle + Dockerfile + cert-bind-mount + dev-proxy/README
  bring-up rewrite is fully specified; **ask the user before proceeding**.
- Smoke test on the user's docker daemon (28.3.0 confirmed installed) once wired:

```
cd examples/pacific-atoll/dev-proxy
./mkcert.sh
./gradlew runDevProxy
docker ps | grep pacific-atoll-dev-proxy
curl -vk https://dev.archipelago-architecture.com:8443/ | head -20
```

  followed by the GIS sign-in end-to-end (proven in
  `dev-log/authentication/atoll-integration-step5-…md`).
- Test file. Add `DockerImagePluginTest.groovy` once the consumer wiring green-lights
  the design; the plan calls for JUnit 4 coverage of DSL defaults, validation, and
  absolute-path handling.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImageExtension.groovy` | 2026-11-04 19:40 | New: DSL POJO with defaults + `resolveImageRef()` helper. 62 lines. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImageSupport.groovy` | 2026-11-04 19:40 | New: `isDockerAvailable()` + `imageExistsLocally()` + three pure command composers. 106 lines. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImagePlugin.groovy` | 2026-11-04 19:40 | New: `Plugin<Project>`; `dockerImage` extension + 4 tasks (`dockerBuildImage`, `dockerRunImage`, `dockerBuildAndRun`, `dockerStop`); honours `-Parchipelago.docker.skip=true`. 211 lines. |
| `build-plugin/build.gradle` | 2026-11-04 19:40 | Add: `dockerImagePlugin { … }` registration in `gradlePlugin { plugins { … } }` block. `java-gradle-plugin` auto-generates `META-INF/gradle-plugins/archipelago.docker-image.properties`. |
| `build-plugin/README.md` | 2026-11-04 19:40 | Add: row to "Archipelago Module Type Plugins" table + bullet under "What These Plugins Standardize" §"Containerization". |
| `dev-log/docker-build-plugin/docker-image-plugin-plan.md` | 2026-11-04 19:40 | Annotation: `META-INF/gradle-plugins/archipelago.docker-image.properties` is auto-generated by `java-gradle-plugin` (was: planned hand-written; would have conflicted). |
| `dev-log/docker-build-plugin/docker-image-plugin-impl-scaffolding.md` | 2026-11-04 19:40 | New: this session log. |
| `dev-log/docker-build-plugin/README.md` | 2026-11-04 19:40 | Append: chronology bullet pointing at this session log. |

## Implementation revision (build-only)

User asked to **drop the docker run half entirely** from this plugin. Rationale:

- The plugin should be a **strictly build-only** chokepoint (`docker build` from a consumer's `Dockerfile` + sensible defaults). Run/stop orchestration is a consumer concern — a future sibling plugin (`archipelago.docker-runner`), a Compose manifest, or a wrapper script.
- The original four-task shape (`dockerBuildImage` + `dockerRunImage` + `dockerBuildAndRun` + `dockerStop`) bundled too many concerns. The `dev-proxy` was close to forcing one of those choices; pulling the run half out lets the next session pick deliberately.
- `DockerImageSupport` already isolates command composition (`composeBuildCommand` is pure). Future `archipelago.docker-runner` would re-use the same helpers + add `composeRunCommand`/`composeRemoveCommand` if/when needed; the seam is already clean.

### What changed in this revision

- **`DockerImageExtension.groovy`** — 62 → 37 lines. Dropped run-only fields: `runPorts`, `runVolumeMounts`, `runArgs`, `containerName`, `networkMode`. Kept: `dockerfile`, `imageName`, `tag`, `buildContext`, `buildArgs`, `skip`, `resolveImageRef()`.
- **`DockerImageSupport.groovy`** — 106 → 56 lines. Dropped: `imageExistsLocally`, `composeRunCommand`, `composeRemoveCommand`. Kept: `isDockerAvailable`, `composeBuildCommand`.
- **`DockerImagePlugin.groovy`** — 211 → 129 lines. Dropped: `dockerRunImage`, `dockerBuildAndRun`, `dockerStop` tasks; the `containerName` default; the `shouldSkip` + `guardDockerAvailable` retained (used by the build task's precheck).
- **`build-plugin/README.md`** — table row text updated (drop mentions of run/stop/buildAndRun); the "Containerization" bullet updated to a single-task description.

### Verification (post-revision)

`./gradlew :build-plugin:compileGroovy --rerun-tasks` will be the next verification step in the file. See "Recommended next steps" below.

### Effect on the dev-proxy plan

The planned dev-proxy `build.gradle` had `dockerImage { runPorts = […]; runVolumeMounts = […]; containerName = '…' }` and aliased `runDevProxy = dockerBuildAndRun`. With the build-only plugin:

- These run-side fields are gone from the extension; the planned `build.gradle` DSL snippet no longer parses.
- A new run path is needed (Compose manifest? `mkcert.sh` + a wrapper `.sh` that does `docker run -d …`?). The next session decides; the plan §"Planned Changes > examples/pacific-atoll/dev-proxy/" will be revised accordingly.

## Change log (continued)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImageExtension.groovy` | 2026-11-04 19:55 | Trim: drop run-only fields (runPorts, runVolumeMounts, runArgs, containerName, networkMode). 62 → 37 lines. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImageSupport.groovy` | 2026-11-04 19:55 | Trim: drop imageExistsLocally, composeRunCommand, composeRemoveCommand. 106 → 56 lines. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImagePlugin.groovy` | 2026-11-04 19:55 | Trim: drop dockerRunImage, dockerBuildAndRun, dockerStop tasks + containerName default. 211 → 129 lines. |
| `build-plugin/README.md` | 2026-11-04 19:55 | Update: row in "Archipelago Module Type Plugins" table; "Containerization" bullet under "What These Plugins Standardize" — both reflect build-only. |
| `dev-log/docker-build-plugin/docker-image-plugin-plan.md` | 2026-11-04 19:55 | Update: Design Choice #3 reflects build-only; add "Plan revision 2 (build-only revision)" inline. |
| `dev-log/docker-build-plugin/docker-image-plugin-impl-scaffolding.md` | 2026-11-04 19:55 | Append: "Implementation revision (build-only)" section + extended change log. |
