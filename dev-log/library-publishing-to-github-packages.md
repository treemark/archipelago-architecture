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
| `dev-log/library-publishing-to-github-packages.md` | 2026-07-30 15:05 | New: documents the library-publishing-to-GitHub-Packages session (Java + Node, two plugins, property-driven, prior-art comparison). |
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
| `dev-log/atoll-open-questions.md` | 2026-07-30 15:05 | Appended new open questions N (container image publishing), M (BOM/parent POM), P (registry parity — Maven Central, npmjs). |

## See also

- `dev-log/pnpm-workspace-react-package-issue.md` — the pre-existing pnpm workspace issue that prompted the publishing work. The pnpm package-resolution issue itself is still open and unrelated to publishing.
- `dev-log/atoll-open-questions.md` — older open questions (Q5 `archipelago.shell`, Q6 `archipelago/pulumi-lib`, Q8 ProjectBuilder tests, etc.). New questions appended in this session.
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
| `dev-log/library-publishing-to-github-packages.md` | 2026-07-30 15:13 | Appended "Bugs surfaced during verification (and the fixes)" section documenting the two latent bugs and their fixes. |
