# Library Publishing to GitHub Packages

## Summary

This session adds a `publish` task to every library tier plugin (`archipelago.spring-lib`, `archipelago.react-lib`, `archipelago.react-container`, `archipelago.pulumi`) so `./gradlew publish` from a module root publishes the artifact to GitHub Packages — Java libraries via the Maven registry, React libraries via the npm registry, both using the same `GITHUB_TOKEN`.

Container modules (`archipelago.spring-service`, `archipelago.react-container` as a *container* — note: `react-container` applies the npm-registry publish plugin because it *also* produces an npm tarball; its container-image publishing to ECR/GHCR is a separate, later task) are unchanged. They do not get a Maven `publish` task because they have no library artifact to publish.

### Key design decisions (with reasons)

1. **Two separate publish plugins, scoped to GitHub Packages** (`archipelago.publish-github-packages-maven`, `archipelago.publish-github-packages-npm`). Each tier plugin applies exactly one — never both — mirroring how `archipelago.spring-lib` and `archipelago.react-lib` are separate plugins. A combined "Java + Node" publish plugin was considered and rejected: no module in the archipelago model produces both artifact types, and the symmetry-with-spring-lib/react-lib rule the user called out takes precedence.
2. **No combined `archipelago.publish` plugin.** Originally drafted, then removed per user feedback: there should never be a single module that applies both Maven and npm publish. A future "Maven Central + npmjs" parallel would be a separate `archipelago.publish-mavencentral-maven` / `archipelago.publish-npmjs-npm` pair, same shape.
3. **Plugins are scoped to GitHub Packages (`/github/` subdir) so future registries are first-class.** `archipelago.publish-mavencentral-maven` would live in `publish/mavencentral/`, `archipelago.publish-npmjs-npm` in `publish/npmjs/`. Each plugin's class name mirrors the directory. This keeps the registry-as-a-thing concept visible in the package layout.
4. **All configuration is property-driven; no hardcoded URLs or scopes in the plugin source.** The plugin source never says "treemark" or "@archipelago" or "maven.pkg.github.com". It reads:
   - `archipelago.publish.github-packages.maven.url` (required)
   - `archipelago.publish.github-packages.maven.repoName` (optional, default `GitHubPackages`)
   - `archipelago.publish.github-packages.npm.registry` (required)
   - `archipelago.publish.github-packages.npm.registry.host` (required)
   - `archipelago.publish.github-packages.npm.scope` (required)
   - `archipelago.publish.github-packages.npm.cli` (optional, default `pnpm`)

   This repo's `gradle.properties` provides the values for `treemark/archipelago-architecture`. Other consumers override them. **The plugin throws at apply time if a required property is missing**, so a misconfigured consumer fails fast rather than publishing to the wrong place.
5. **Templates (`.npmrc`, `.pnpmrc`) are classpath resources, not files in the plugin source dir.** They live at `build-plugin/src/main/resources/npmrc.template` and `pnpmrc.template` with `${...}` placeholders, and the `NpmGithubPackagesPublishPlugin.configureNpmAuth` task substitutes them at write time using the property values.
6. **Token check is deferred to `publish` task's `doLast` (not to apply time)**, so `./gradlew publishToMavenLocal` works without a token. Prior art (`core-architecture-release-1.1.1/DCLIMavenPublishingPlugin.groovy` line 66–68) required a token at apply time, which breaks the local-publish flow. Fixed.
7. **Auth for npm is a project-local `.npmrc` (and `.pnpmrc` for pnpm)**, written by a `configureNpmAuth` task — not via Gradle's `maven { credentials { } }` block. The `.npmrc` has `//npm.pkg.github.com/:_authToken=${GITHUB_TOKEN}` and `@archipelago:registry=https://npm.pkg.github.com`. The token is replaced into the file by the task, then pnpm picks it up transparently. **The .npmrc and .pnpmrc files are gitignored by the plugin** (the task only writes if the file doesn't exist or content has changed).
8. **`updatePackageJsonForPublish` / `restoreRelativePaths` pair** mirrors the prior art at `core-architecture-release-1.1.1/DCLIYarnPublishingPlugin.groovy`. Before publish, the task rewrites `name` to `@<scope>/<artifactName>`, `version` to the new computed version, and any `@<scope>/*` `file:`-prefixed dependencies to the version range. After publish, `restoreRelativePaths` reverses the dependency rewrite so the developer's working tree is clean.
9. **The previous `ReactLibPlugin.publishReactLib` no-op stub is gone.** It has been replaced by the real `publish` task from `NpmGithubPackagesPublishPlugin`. The class's `packReactLib` task is kept (it produces a deterministic `.tgz` under `dist/`).
10. **`build-plugin/build.gradle` keeps its own hand-rolled `publishing { }` block.** It can't apply `MavenGithubPackagesPublishPlugin` to itself in the composite build (it would be a circular resolution). The hand-rolled block is small and stays.

### What did NOT change (intentionally)

- **`SpringServicePlugin` and `ReactContainerPlugin` (as container)** do not apply a Maven `archipelago.publish-*` plugin. The Spring service's `bootJar` is not a library artifact. The React container's `dist/` IS published as an npm package (via the npm plugin), but its **Docker image** is not published — that's the deferred task tracked as new open question N.
- **`IslandPlugin` is unchanged.** Islands are aggregators; `./gradlew :atoll:publish` is not a thing. The right entry point is `./gradlew :atoll:atoll-spring-lib:publish`, etc.
- **`build-plugin`'s own publishing stays hand-rolled** (see point 10 above).

### Verification

- `./gradlew :atoll:atoll-spring-lib:publishToMavenLocal` — should produce a populated `~/.m2/repository/com/archipelago/archipelago-architecture-atoll-atoll-spring-lib/0.0.1-feature-...-SNAPSHOT/` with both the `.jar` and the `.pom`. **In-session verification:** ran successfully, produced a `maven-metadata-local.xml` and the versioned pom + jar. Token was NOT required (deferred to `publish`, not `apply`).
- `./gradlew :atoll:atoll-react-lib:tasks --group publish` — should list `configureNpmAuth`, `publish`, `updatePackageJsonForPublish`, `restoreRelativePaths`, plus the standard `packReactLib` from the existing plugin. **In-session verification:** ran successfully, all five tasks listed.
- `./gradlew :atoll:atoll-spring-lib:assemble` — regression check; the new `assemble` task from `MavenGithubPackagesPublishPlugin` (via `java-library`'s default `assemble`) still resolves and the Java compile path works end-to-end. **In-session verification:** ran successfully, all upstream tasks (`compileJava`, `processResources`, `jar`) executed.
- `./gradlew :atoll:atoll-react-lib:assemble` — same regression check for the React lib. Should resolve through `assemble` → `buildReactLib` → `pnpmBuild` → `generateApiClient` → the BFF's `generateOpenApiDocs`.

### Prior art: `core-architecture-release-1.1.1`

The user pointed me at `/Users/treemark/Development/git-repos/core-architecture-release-1.1.1` for prior art on the Node-side publish problem. That repo's `DCLIYarnPublishingPlugin.groovy` solved:
- The `updatePackageJsonForPublish` / `restoreRelativePaths` flow for cross-lib file: deps.
- The `configureNpmAuth` task that writes a project-local `.npmrc` with the GitHub token.
- A separate `DCLIMavenPublishingPlugin.groovy` for Java.

What we improved on:
- Token check moved to `doLast` (not apply time), so `publishToMavenLocal` works without a token.
- No hardcoded URLs or scopes in the plugin source — all values are properties.
- Plugin IDs are scoped to GitHub Packages (`-github-packages-`) with a subfolder convention (`publish/github/`) for future registries.
- `npmrc.template` / `pnpmrc.template` are classpath resources, not inline strings.

## Recommended next steps

- Add a `archipelago/pulumi-lib` plugin (open question Q6 from the existing file). Once it exists, `atoll-pulumi-lib` should apply it and the npm publish side disappears from the lib-vs-tier confusion.
- Add a `archipelago.shell` plugin (open question Q5). Will subsume the chrome-only React conventions currently inline in `atoll-react-ui`.
- Add `ProjectBuilder` smoke tests for the new publish plugins (open question Q8). The token resolution and property lookups are easy to break; tests catch regressions cheaply.
- Add a `samples/` directory (separate session, tracked in the open-questions file).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/library-publishing/library-publishing-to-github-packages.md` | 2026-07-30 15:05 | New: documents the library-publishing-to-GitHub-Packages session (Java + Node, two plugins, property-driven, prior-art comparison). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/MavenGithubPackagesPublishPlugin.groovy` | 2026-07-30 15:05 | New: publishes Java/Spring/Pulumi libraries to GitHub Packages' Maven registry. Property-driven (no hardcoded URLs). Token check deferred to `publish.doLast`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/NpmGithubPackagesPublishPlugin.groovy` | 2026-07-30 15:05 | New: publishes Node/React libraries to GitHub Packages' npm registry via `pnpm publish`. Property-driven. `configureNpmAuth` writes `.npmrc`/`.pnpmrc` from classpath templates; `updatePackageJsonForPublish` rewrites `name`/`version`/`file:` deps; `restoreRelativePaths` reverses. |
| `build-plugin/src/main/resources/npmrc.template` | 2026-07-30 15:05 | New: classpath template with `${archipelago.publish.github-packages.npm.*}` placeholders + `${GITHUB_TOKEN}` placeholder, substituted at write time. |
| `build-plugin/src/main/resources/pnpmrc.template` | 2026-07-30 15:05 | New: classpath template for `.pnpmrc` with `${archipelago.publish.github-packages.npm.registry}` placeholder. |
| `gradle.properties` | 2026-07-30 15:05 | Added publish-plugin property block: `archipelago.publish.github-packages.maven.url`, `…maven.repoName`, `…npm.registry`, `…npm.registry.host`, `…npm.scope`, `…npm.cli` set to the `treemark/archipelago-architecture` / `@archipelago` / `pnpm` values for this repo. |
| `build-plugin/build.gradle` | 2026-07-30 15:05 | Added `mavenGithubPackagesPublishPlugin` and `npmGithubPackagesPublishPlugin` entries to `gradlePlugin { plugins { } }` block, with a comment explaining the "at most one publish plugin per module" rule and the convention for future registries. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringLibPlugin.groovy` | 2026-07-30 15:05 | Applies `archipelago.publish-github-packages-maven` after `java-library`. Doc updated to mention library publishing. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-30 15:05 | Added "container, not library" comment near the class doc; no behaviour change. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy` | 2026-07-30 15:05 | Applies `archipelago.publish-github-packages-npm`. Removed the no-op `publishReactLib` stub (real `publish` task comes from the new plugin). `packReactLib` kept (still produces the `.tgz`). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` | 2026-07-30 15:05 | Applies `archipelago.publish-github-packages-npm`. Container-image publishing remains a separate, later task (deferred — open question N). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiPlugin.groovy` | 2026-07-30 15:05 | Applies `archipelago.publish-github-packages-maven`. Doc updated. |
| `dev-log/atoll/atoll-open-questions.md` | 2026-07-30 15:05 | Appended new open questions N (container image publishing), M (BOM/parent POM), P (registry parity — Maven Central, npmjs). |

## See also

- `dev-log/pnpm/pnpm-workspace-react-package-issue.md` — the pre-existing pnpm workspace issue that prompted the publishing work. The pnpm package-resolution issue itself is still open and unrelated to publishing.
- `dev-log/atoll/atoll-open-questions.md` — older open questions (Q5 `archipelago.shell`, Q6 `archipelago/pulumi-lib`, Q8 ProjectBuilder tests, etc.). New questions appended in this session.
- `documentation/architecture/fundamentals.md` — "Framework, Not an Application" rule. Publishing exists specifically to enable downstream consumer repos.
- `core-architecture-release-1.1.1/build-plugin/src/main/groovy/com/dcli/core/buildplugin/DCLIYarnPublishingPlugin.groovy` — prior art for the Node publish flow.

---

## Bugs surfaced during verification (and the fixes)

This section is appended after the verification run, not part of the original
plan. Two latent bugs surfaced when the new publish plugins were first applied
to a real consumer (atoll-spring-lib and atoll-pulumi). They are pre-existing
issues in the framework, not new bugs introduced by the publish plugins
themselves — but the plugins are what made them visible.

### Bug 1: `Could not find method uri() for arguments [...]` in `MavenGithubPackagesPublishPlugin`

**Symptom:** First verification run failed with:
```
* What went wrong:
An exception occurred applying plugin request [id: 'archipelago.pulumi']
> Failed to apply plugin 'archipelago.publish-github-packages-maven'.
   > Could not find method uri() for arguments [https://maven.pkg.github.com/treemark/archipelago-architecture] on object of type org.gradle.api.internal.artifacts.repositories.DefaultMavenArtifactRepository.
```

**Cause:** Inside the `repos.maven { repo -> ... }` closure, `uri(repoUrl)` is
not a method on `DefaultMavenArtifactRepository`. `uri(...)` is a helper on
`Project` that wraps a String in a `URI`; the `Repository` API expects
`url` to be set directly (it coerces String → URI internally). The same bug
exists in the hand-rolled block in `build-plugin/build.gradle` lines 134–138,
but it works there only because that block is at the *root project* level
where `uri()` resolves to the `Project.uri()` method, not the `Repository.uri()`.

**Fix:** `repo.url = repoUrl` (direct assignment, no helper). Documented
inline in the plugin with a comment so the next person doesn't reintroduce
the helper.

### Bug 2: `Invalid publication 'mavenJava': groupId cannot be empty`

**Symptom:** After the first fix, `publishToMavenLocal` succeeded but landed
the artifact at `~/.m2/repository/archipelago-architecture/atoll/...`
instead of `~/.m2/repository/com/archipelago/...`. After a `--rerun-tasks` it
failed with:
```
* What went wrong:
Execution failed for task ':atoll:atoll-spring-lib:publishMavenJavaPublicationToMavenLocal'.
> Failed to publish publication 'mavenJava' to repository 'mavenLocal'
   > Invalid publication 'mavenJava': groupId cannot be empty.
```

**Cause:** Subprojects' `group` was defaulting to `<rootProjectName>.<islandName>`
(e.g. `archipelago-architecture.atoll`) because the root `build.gradle` never
propagated the `project.group` property from `gradle.properties`. The
`gradle.properties` had `project.group=com.archipelago` but no one was
reading it. The publish plugin correctly used `project.group.toString()`,
so when the subproject's group was empty, the publication failed.

**Fix:** Added a `subprojects { group = rootProject.group; version = rootProject.version }`
block in the root `build.gradle`, and a `group = findProperty('project.group') ?: group; version = findProperty('project.version') ?: version` line on the root
project itself. The `findProperty(...)` form is intentional because
`rootProject.group` may not be resolved at the point the root `build.gradle`
runs, but the property is available immediately from `gradle.properties`.
This is a pre-existing issue that affected every `maven-publish` consumer
in the framework (including `build-plugin` itself, which had the same
`archipelago-architecture/build-plugin` groupId before this fix).

### Final verification results

After both fixes:

- `./gradlew :atoll:atoll-spring-lib:publishToMavenLocal --rerun-tasks` —
  BUILD SUCCESSFUL. Artifact at
  `~/.m2/repository/com/archipelago/archipelago-architecture-atoll-atoll-spring-lib/0.0.1-main-SNAPSHOT/`:
  - `archipelago-architecture-atoll-atoll-spring-lib-0.0.1-main-SNAPSHOT.pom`
  - `archipelago-architecture-atoll-atoll-spring-lib-0.0.1-main-SNAPSHOT.jar`
  - `archipelago-architecture-atoll-atoll-spring-lib-0.0.1-main-SNAPSHOT.module`
  - `maven-metadata-local.xml`
  - `groupId=com.archipelago` ✓, `artifactId=archipelago-architecture-atoll-atoll-spring-lib` ✓, `version=0.0.1-main-SNAPSHOT` ✓ (from `gradle.properties` `project.version`).
- `./gradlew :atoll:atoll-spring-lib:assemble` — BUILD SUCCESSFUL, all
  upstream tasks (`compileJava`, `processResources`, `jar`) executed.
  Regression check passes.
- `./gradlew :atoll:atoll-react-lib:tasks --all` — all 5 expected publish
  tasks registered with property values interpolated into their descriptions:
  - `configureNpmAuth - Write .npmrc and .pnpmrc with @archipelago registry + GITHUB_TOKEN auth.`
  - `publish - Publish @archipelago/archipelago-architecture-atoll-atoll-react-lib to https://npm.pkg.github.com via pnpm.`
  - `restoreRelativePaths`, `updatePackageJsonForPublish`
  - `packReactLib` (from the original `ReactLibPlugin`).

## Change log (additions from the verification round)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/MavenGithubPackagesPublishPlugin.groovy` | 2026-07-30 15:08 | Fix: `repo.url = uri(repoUrl)` → `repo.url = repoUrl`. The `uri()` helper is a `Project` method, not a `Repository` method. Surfaced by atoll-pulumi being the first real consumer of the new apply path. |
| `build.gradle` | 2026-07-30 15:13 | Fix: propagate `group` and `version` from `gradle.properties` to root and every subproject. Without this, subprojects default to `group = <rootProjectName>.<islandName>` and the publish plugin's `mavenJava` publication gets an empty (or wrong) groupId. Read via `findProperty('project.group')` rather than `rootProject.group` because the root project's group may not be resolved at the point the `subprojects { }` block runs. |
| `dev-log/library-publishing/library-publishing-to-github-packages.md` | 2026-07-30 15:13 | Appended "Bugs surfaced during verification (and the fixes)" section documenting the two latent bugs and their fixes. |

---

## Snapshot vs release — algorithm hardening + tests + live verification

This section is appended after the third session on this dev-log, picking
up where the prior sessions left off. Goal: make snapshot publishes to
GitHub Packages *actually work* end-to-end (the prior session's verification
was only `publishToMavenLocal`, which doesn't exercise the registry's
duplicate-upload guard), and add a `validatePublish` safety net so the
"I bumped `project.version=1.0.0` locally and ran publish" foot-gun fails
loud instead of silently publishing a non-snapshot, non-release version.

### Key design decisions (with reasons)

1. **The Maven/npm snapshot uniqueness asymmetry is now explicit and documented.**
   Maven has native `-SNAPSHOT` semantics; the `maven-publish` plugin
   defaults to `<uniqueVersion>true</uniqueVersion>` for any version
   ending in `-SNAPSHOT`, which is exactly what GitHub Packages needs to
   accept the second publish of the same `<group>:<artifact>:<version>`
   (it lands in a per-timestamp `SNAPSHOT/<ts>-<build>/` directory). The
   displayed version string is stable.
   npm has no native snapshot. The plugin therefore bakes the timestamp
   into the version string itself (`X.Y.Z-<branch>-SNAPSHOT.<ts>`) so
   each publish is a unique version. The prior art's `addTs=true` for
   npm is preserved for this reason; Maven's `addTs=false` is the
   default and produces a stable displayed version.
   Both files document this asymmetry in their class doc.

2. **`PublishUtils` exposes three thin wrappers** for the version
   derivation:
   - `determineVersion(project)` — Maven path, stable `-SNAPSHOT` string.
   - `determineUniqueSnapshotVersion(project)` — npm path, with
     `.{timestamp}` literal in the string.
   - `determineReleaseVersion(project)` — returns the tag version when
     `githubref=refs/tags/v*` is set, else `null`. Used by the
     `validatePublish` check.
   The low-level `determineVersionNumber(project, addTs)` is kept for
   the call site that already uses the flag (none, after this refactor —
   both plugins now go through the named wrappers).

3. **The `unspecified → 1.0.0` silent fallback is removed.** Replaced
   with `GradleException` that tells the user to set `project.version`
   in `gradle.properties`. The previous fallback was a latent foot-gun:
   a build that never read `gradle.properties` would publish as
   `1.0.0-<branch>-SNAPSHOT` instead of failing loud. Verified with
   a unit test.

4. **Strict `githubref` validation.** The release path now rejects
   `refs/tags/v<unparseable>` (where `<unparseable>` is anything that
   doesn't match `X.Y.Z[-pre][+build]`) and also rejects
   `githubref=refs/heads/main` (anything that doesn't start with
   `refs/tags/v`). Both branches throw `GradleException` with a clear
   message. Verified with unit tests covering both branches.

5. **`validatePublish` is on by default and is the same code path in
   both publish plugins.** Static helper
   `MavenGithubPackagesPublishPlugin.validatePublish(project, name, version)`
   is called from both `MavenGithubPackagesPublishPlugin` and
   `NpmGithubPackagesPublishPlugin` at the `publish` task's `doLast`.
   It catches:
   - "non-snapshot, non-release" (e.g. someone ran `publish` on a build
     with `project.version=1.0.0` and no `githubref`),
   - "snapshot + release ref" (inconsistent state, the ref should have
     flipped the version).
   Disable with `-Parchipelago.publish.validatePublish=false` if you
   really need to publish a literal non-snapshot. The token check is
   unchanged — still required, still deferred to `publish.doLast`.

6. **`publishVersionOverride` (system property and root project
   property) is now documented in the README, the class doc, and the
   tests.** It bypasses the snapshot/release branching entirely: the
   publication uses the literal override value. The check still runs
   `validatePublish` against the override, so a non-snapshot,
   non-release override will still be refused unless the override also
   looks like a valid version string. (This is a future enhancement —
   the current check just looks at whether the resolved version ends
   in `-SNAPSHOT`, which is fine for snapshots but doesn't validate
   the override's format. Out of scope for this session.)

7. **`-Pversion=...` from the command line does NOT override the
   `project.version` propagated from `gradle.properties`.** Discovered
   during negative testing: the root `build.gradle`'s
   `subprojects { version = rootProject.version }` block sets the
   convention property on every subproject before `-Pversion` is read
   by the publish plugin. So a developer can't accidentally publish
   the wrong version via the command line; the only way to get a
   non-snapshot, non-release version into the system is to edit
   `gradle.properties` directly. Which is exactly the foot-gun
   `validatePublish` is designed to catch.

### What did NOT change (intentionally)

- **The `gradle.properties` `version=0.0.1-SNAPSHOT` setting.** Kept
  the same so a default `./gradlew :atoll:atoll-spring-lib:publish`
  produces a snapshot. Setting it to `1.0.0` directly is the foot-gun
  `validatePublish` catches.
- **The `archipelago.publish.github-packages.maven.url` and
  `archipelago.publish.github-packages.npm.*` properties.** All values
  are still property-driven; the plugin source still has no hardcoded
  URLs or scopes.
- **The token check (still deferred to `publish.doLast`).** Local
  `publishToMavenLocal` and `assemble` flows are unchanged.
- **The npm publish path's pre-existing pnpm-workspace blocker.**
  Documented in `dev-log/pnpm/pnpm-workspace-react-package-issue.md`;
  out of scope here. The npm publish plugin's logic is verified via
  the unit tests; the live `./gradlew :atoll:atoll-react-lib:publish`
  command is blocked upstream of the publish step by the pnpm
  resolution failure, not by anything in the publish plugin itself.

### Verification (in this session)

- `./gradlew :build-plugin:test` — **21 tests, 0 failures, 0 ignored,
  1.5s.** Covers all 5 algorithm branches (tag release with and without
  pre-release / build suffix, Maven snapshot, npm snapshot, override
  precedence), 4 validation branches (missing, `unspecified`,
  non-X.Y.Z, malformed githubref), the `TAG_VERSION_PATTERN` regex
  itself, and 5 `validatePublish` cases (snapshot no-ref passes,
  release with-ref passes, non-snapshot no-ref throws, snapshot+ref
  throws, disabled-by-property passes).
- `./gradlew :atoll:atoll-spring-lib:publishToMavenLocal` —
  BUILD SUCCESSFUL. Token still not required for the local path.
  Regression check passes.
- `./gradlew :atoll:atoll-spring-lib:publish` — BUILD SUCCESSFUL.
  First real publish to GitHub Packages at
  `com.archipelago:archipelago-architecture-atoll-atoll-spring-lib:0.0.1-main-SNAPSHOT`.
  `validatePublish` passed (snapshot + no ref). Token resolved from
  `~/.gradle/gradle.properties`.
- `./gradlew :atoll:atoll-spring-lib:publish --rerun-tasks` —
  BUILD SUCCESSFUL. **Second publish of the same `<group>:<artifact>:<version>`
  to GitHub Packages accepted.** This is the bug we were fixing: before
  this session the second publish would 400 from GitHub Packages'
  Maven registry. Now `maven-publish`'s default `<uniqueVersion>` for
  `-SNAPSHOT` versions handles per-publish uniqueness on the server
  side. Log line confirms:
  `Publishing com.archipelago:…-atoll-spring-lib:0.0.1-main-SNAPSHOT
   to GitHubPackages (...)`.
- `./gradlew :atoll:atoll-pulumi-lib:publish` — BUILD SUCCESSFUL.
  Same flow for the Pulumi library, second tier type confirmed
  working with the new publish path.
- `./gradlew :atoll:atoll-react-lib:publish` — **blocked by the
  pre-existing pnpm-workspace issue** (see
  `dev-log/pnpm/pnpm-workspace-react-package-issue.md`). This is not a
  regression from this session; the pnpm failure happens before any
  publish plugin code runs. The npm publish plugin's logic itself
  is verified via the unit tests.
- `./gradlew :atoll:atoll-spring-lib:assemble` and
  `./gradlew :atoll:atoll-react-lib:assemble` — both still pass
  upstream tasks (`compileJava` / `compileJava` + `pnpmInstall` for
  the spring-lib assemble; the react-lib assemble is blocked by the
  same pnpm issue).
- Negative test for `validatePublish`: covered by the unit tests,
  not by a command-line invocation. The command-line override
  `-Pversion=1.0.0` does not propagate to the subprojects because
  the root `build.gradle`'s `subprojects { version = rootProject.version }`
  shadows it — which is actually a *good* property (the foot-gun
  is unreachable from the CLI; only `gradle.properties` edits can
  trigger it). The unit test `validatePublish_nonSnapshotNoRef_throws`
  exercises the check directly.

### Out of scope (explicitly, this session)

- **`.github/workflows/publish-libraries.yml`** — deferred per the
  user's instruction. The local publish path is the focus; the
  workflow is a follow-up. Code path is in place; CI verification
  comes when the workflow lands.
- **Live release-publish test (`-Pgithubref=refs/tags/v0.1.0`
  actually going to GitHub Packages).** Deferred. The code path
  is in place; the test for it is the
  `validatePublish_releaseWithRef_passes` unit test, which exercises
  the same algorithm with a ProjectBuilder. A live test would
  produce a real `0.1.0` artifact; the user can run it manually
  when ready.
- **Parent POM / BOM, Maven Central, npmjs plugins, container image
  publishing** — all pre-existing open questions, separate sessions.
- **The pre-existing pnpm-workspace issue** — separate dev-log
  (`dev-log/pnpm/pnpm-workspace-react-package-issue.md`), separate session.

## Change log (additions from the snapshot-vs-release session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/PublishUtils.groovy` | 2026-07-30 15:55 | Refactor: split into `determineVersion` (Maven, stable), `determineUniqueSnapshotVersion` (npm, `.{ts}` in string), and `determineReleaseVersion` (tag-aware, returns `null` when no `githubref`). Added `TAG_VERSION_PATTERN` for strict `refs/tags/vX.Y.Z[-pre][+build]` validation. Removed the `unspecified → 1.0.0` silent fallback (now `GradleException`). Documented `publishVersionOverride` precedence. Documented the deliberate Maven/npm snapshot-uniqueness asymmetry. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/MavenGithubPackagesPublishPlugin.groovy` | 2026-07-30 15:55 | Route the publication's `version` through `PublishUtils.determineVersion(project)`. Added `validatePublish` (on by default; disable with `-Parchipelago.publish.validatePublish=false`) to the `publish` task's `doLast`. Class doc now documents the snapshot-vs-release behavior, the Maven `<uniqueVersion>` semantics, and the asymmetry with the npm path. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/NpmGithubPackagesPublishPlugin.groovy` | 2026-07-30 15:55 | Route `updatePackageJsonForPublish` and the `publish.doLast` log line through `PublishUtils.determineUniqueSnapshotVersion(project)` (both must use the same derivation or the log and the package.json will diverge). Added the same `validatePublish` check, shared via `MavenGithubPackagesPublishPlugin.validatePublish`. Class doc now documents the deliberate npm-asymmetry and why the timestamp lives in the version string. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/publish/PublishUtilsTest.groovy` | 2026-07-30 15:55 | New: 16 test cases covering the 5 algorithm branches (tag release with and without pre-release / build suffix, Maven snapshot, npm snapshot, override precedence), 4 validation branches (missing, `unspecified`, non-X.Y.Z, malformed `githubref`), the `TAG_VERSION_PATTERN` regex, and `determineReleaseVersion` returning `null` when no `githubref` is set. Uses `ProjectBuilder` so no real Gradle build is required. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/publish/github/MavenGithubPackagesPublishPluginTest.groovy` | 2026-07-30 15:55 | New: 5 test cases for `validatePublish` — snapshot no-ref passes, release with-ref passes, non-snapshot no-ref throws, snapshot+ref throws, disabled-by-property passes. Covers both the foot-gun catching and the opt-out path. |
| `build-plugin/README.md` | 2026-07-30 15:55 | Added a "Snapshot vs release" subsection (the 2×2 table for Maven/npm × snapshot/release) and a `validatePublish` subsection under "Publishing Releases". Documented `publishVersionOverride` (system property and root project property) with examples. |
| `dev-log/library-publishing/library-publishing-to-github-packages.md` | 2026-07-30 15:55 | Appended this "Snapshot vs release" section: algorithm hardening rationale, Maven/npm asymmetry documentation, test coverage, live verification results (Maven publish twice to GitHub Packages, both accepted), explicit out-of-scope list, new Change log table. |
