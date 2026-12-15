# Build Plugin Module Documentation

**Parent:** [modules/](../README.md)

**Type:** Library

## Summary

The build-plugin module provides Gradle plugins that define island module types and conventions.

## Module Structure

```
build-plugin/
├── build.gradle                         # Plugin build configuration
├── settings.gradle                      # Composite-build friendly settings
└── src/main/
    ├── groovy/com/archipelago/plugins/
    │   ├── SamplePlugin.groovy          # Example plugin
    │   ├── git/
    │   │   └── GitSupport.groovy        # Git operations
    │   ├── publish/
    │   │   ├── PublishUtils.groovy      # Publishing utilities (naming, versioning)
    │   │   └── github/                  # GitHub Packages publish plugins
    │   │       ├── MavenGithubPackagesPublishPlugin.groovy
    │   │       └── NpmGithubPackagesPublishPlugin.groovy
    │   ├── dockerimage/                 # archipelago.docker-image
    │   ├── container/                   # shared container scaffolding (Dockerfile/nginx.conf)
    │   ├── react/                       # archipelago.react-{lib,container}
    │   ├── spring/                      # archipelago.spring-{lib,service}
    │   ├── pulumi/                      # archipelago.pulumi
    │   ├── island/                      # archipelago.island, scaffoldIsland
    │   └── shell/                       # ShellUtils
    └── resources/
        ├── npmrc.template               # Templated .npmrc (NPM publish)
        └── pnpmrc.template              # Templated .pnpmrc (NPM publish)
```

## Archipelago Module Type Plugins

The build-plugin defines Gradle plugins for each module type:

| Plugin | Purpose | Applies a publish plugin? |
|--------|---------|---------------------------|
| `archipelago.island` | Island aggregator (contains tier submodules) | No |
| `archipelago.react-lib` | Shared React components | `archipelago.publish-github-packages-npm` |
| `archipelago.react-container` | React Docker container / deployable | `archipelago.publish-github-packages-npm` (library); container-image publish is opt-in via `archipelago.publish-container-ecr` |
| `archipelago.spring-lib` | Shared Spring logic | `archipelago.publish-github-packages-maven` |
| `archipelago.spring-service` | Deployable Spring Boot service / BFF | No library publish — applying `archipelago.publish-container-ecr` scaffolds a Dockerfile + stages the bootJar (D42–D45) |
| `archipelago.pulumi` | Shared Pulumi patterns, VPC, messaging | `archipelago.publish-github-packages-maven` |
| `archipelago.scaffold` | Registers the `scaffoldIsland` root task; auto-provisions Node/pnpm via `com.github.node-gradle.node` | No |
| `archipelago.docker-image` | Generic `docker build` wrapper for consumer modules that ship their own `Dockerfile`. Registers a single `dockerBuildImage` task wired into `assemble` (registers a local `assemble` if the consumer has none), so `./gradlew assemble` — from the root or on the consumer — builds the image as part of the standard "build everything" task graph. First consumer: `examples:pacific-atoll/dev-proxy/` (wired in that subproject's `build.gradle`, landed 2026-11-05). Build-only by design — run/stop orchestration is the consumer's responsibility (Compose, wrapper script, or a future sibling plugin). | No |

### What These Plugins Standardize

- **Naming**: `island-tier-lib` conventions (see `PublishUtils.determineArtifactName`)
- **Build**: Dependency configuration, artifact types
- **Structure**: Source directory layouts
- **Publication**: `archipelago.publish-github-packages-maven` for Java, `archipelago.publish-github-packages-npm` for Node
- **Containerization**: `archipelago.docker-image` registers a single `dockerBuildImage` Gradle task wired into `assemble` (registers a local `assemble` if the consumer has none), so `./gradlew assemble` from the root builds every consumer's docker image in one pass. Consumers own the `Dockerfile` + their own run path. Honours `-Parchipelago.docker.skip=true`. See `dev-log/docker-build-plugin/docker-image-plugin-plan.md` for the design and trade-offs.

## Pulumi Stack Config (`archipelago.pulumi-stack`)

`StackConfig` resolves `Pulumi.TEMPLATE.yaml` then `Pulumi.<stack>.yaml` (per-stack wins):

- Bare template keys are qualified with `projectName` (`network` → `<project>:network`) before the merge, so a per-stack qualified key overrides it instead of colliding.
- A map is Pulumi's `{secure}` (or `value`-only) envelope only in those shapes; any other map is written as a JSON string so `Config.requireObject` can read nested config.
- `PulumiEventFormatter` counts `error` diagnostics and `PulumiRunner` fails the task on any of them — the Automation API returns normally despite `1 errored`.
- pulumi-java 1.17.0 parses stack outputs as `Map<String,String>`, so a list/object output throws *after* a successful `up`; when the summary event was seen and the cause is a Gson parse error, `PulumiRunner` reads the outputs with `pulumi stack output --json` (masked + `--show-secrets`) and prints non-strings as JSON.
- The inline program runs with the module's classloader as the thread context loader, so `ServiceLoader` finds `META-INF/services` providers in the module's jars.

## Library Publishing Plugins

Two publish plugins, both scoped to GitHub Packages. Each tier library module
applies exactly one — never both — mirroring the spring-lib / react-lib split.

| Plugin | Format | Configuration properties (all required unless noted) |
|--------|--------|-----------------------------------------------------|
| `archipelago.publish-github-packages-maven` | Maven | `archipelago.publish.github-packages.maven.url` (required), `…maven.repoName` (optional, default `GitHubPackages`) |
| `archipelago.publish-github-packages-npm`    | npm    | `archipelago.publish.github-packages.npm.registry` (required), `…npm.registry.host` (required), `…npm.scope` (required), `…npm.cli` (optional, default `pnpm`) |

## Container Image Publishing (ECR)

`archipelago.publish-container-ecr` (D39–D41) publishes a service image to ECR.
It applies `archipelago.docker-image` and adds two tasks:

| Task | What it does |
|------|--------------|
| `ecrEnsureRepository` | **Verifies** the repository exists; creates it only when `containerPublish { createOnMissing = true }` (needs `ecr:CreateRepository`). Repositories are account-level and created by `scripts/aws-bootstrap.sh` from `scripts/lib/ecr-repos.txt`. |
| `dockerPublishImage` | `dependsOn ecrEnsureRepository, dockerBuildImage`: probe the tag → `aws ecr get-login-password` piped to `docker login --password-stdin` → tag → push. |

- Repository name = the Gradle project path with the root project dropped (D40):
  `:examples:pacific-atoll:atoll-spring-service` →
  `examples/pacific-atoll/atoll-spring-service`.
- Tag = `<branch>-<short-sha>`, overridden by `containerPublish.tag` / `tagOverride`
  / `-Parchipelago.ecr.tag` (D41). Tags are `IMMUTABLE`, so re-publishing an
  existing tag is a logged no-op instead of a failure.
- No literals: the registry comes from `AwsProvider.containerRegistry`, the
  identity from `AwsIdentity` (D30). Honours `-Parchipelago.docker.skip=true`.
- Consumers: `examples:pacific-atoll:atoll-spring-service`,
  `examples:seashell-island:spring-service`.
- **Runtime-agnostic by construction (D42–D45):** the plugin never knows what is
  in the image. `spring-service` and `react-container` scaffold a stock
  Dockerfile (+ `nginx.conf` for react) and register `stageContainerContext`
  (staging the payload into `build/docker/`) when `archipelago.docker-image` is
  applied; `dockerImage.dependsOn` wires the build. The Java image declares no
  port; nginx listens on 80.
- Container-scaffold knobs: `-Parchipelago.container.staticDir` (react static
  dir, default `dist`; atoll uses `dist-spa`),
  `-Parchipelago.<tier>.scaffoldDockerfile=false` (escape hatch), and
  `-Poverwrite=true` (regenerate the Dockerfile).

### Adding a new registry

Plugins for other registries (Maven Central, Sonatype OSS, the public npm
registry, JitPack, private Artifactory) follow the same convention and live
in `build-plugin/src/main/groovy/com/archipelago/plugins/publish/<registry>/`:

- `Maven<Registry>PublishPlugin.groovy` — Maven-format artifacts
- `Npm<Registry>PublishPlugin.groovy`    — npm-format artifacts

The class implements `Plugin<Project>`, reads all registry-specific
configuration from `archipelago.publish.<registry>.*` Gradle properties, and
registers a `publish` task with the same shape as the GitHub Packages
variants. No framework change required — just add the plugin to
`build-plugin/build.gradle`'s `gradlePlugin { plugins { } }` block.

## Using Module Plugins

```groovy
// For islands (aggregates tier submodules)
plugins {
    id 'archipelago.island'
}

// For tier libraries (publishes to GitHub Packages)
plugins {
    id 'archipelago.spring-lib'    // also applies archipelago.publish-github-packages-maven
    id 'archipelago.react-lib'     // also applies archipelago.publish-github-packages-npm
}
```

## Existing Utility Plugins

| Plugin | Purpose |
|--------|---------|
| `GitSupport` | Git operations |
| `PublishUtils` | Publishing utilities (naming, versioning) |
| `ShellUtils` | Shell command utilities |

## Building the Plugin Module

```bash
./gradlew :build-plugin:build
./gradlew :build-plugin:jar
```

## Developing Plugin Changes

This repository uses a **Gradle composite build** to resolve `build-plugin` from source during local development. This means plugin changes are picked up automatically on the next build — no publish step and no `--refresh-dependencies` required.

This is configured in `settings.gradle`:

```groovy
pluginManagement {
    includeBuild 'build-plugin'
}
```

Gradle substitutes the published `build-plugin` artifact with the local source build transparently. After modifying plugin code, simply run your normal build:

```bash
./gradlew assemble
```

Plugin changes are compiled and applied automatically.

> **Tip**: With the composite build in place, you can set breakpoints inside plugin source files and step through them during a consumer module build using IntelliJ's Gradle debugger.

## Publishing Releases

### Library publishing (tier modules)

For publishing a tier library to GitHub Packages from a downstream consumer repo:

```bash
# Local-only — no token required
./gradlew :atoll:atoll-spring-lib:publishToMavenLocal
./gradlew :atoll:atoll-react-lib:assemble
./gradlew :atoll:atoll-react-lib:packReactLib   # produces dist/<artifact>.tgz

# Remote — requires GITHUB_TOKEN with write:packages scope
./gradlew :atoll:atoll-spring-lib:publish
./gradlew :atoll:atoll-react-lib:publish
```

The token is resolved from `github_token` (Gradle property) or `GITHUB_TOKEN`
(env var) — same chain the rest of the framework uses. The plugin throws at
`publish` invocation time if the token is missing, so a missing token is
loud and immediate rather than silent.

### Plugin self-publishing (`build-plugin` itself)

For publishing a release of `build-plugin` itself to GitHub Packages:

```bash
./gradlew :build-plugin:publish
```

External consumer repos reference the published artifact via their own
`pluginManagement` block pointing to GitHub Packages — they do not need
the source of this repository.

### Property reference (publish plugins)

```properties
# gradle.properties (this repo's values shown; override per consumer)
archipelago.publish.github-packages.maven.url=https://maven.pkg.github.com/<org>/<repo>
archipelago.publish.github-packages.maven.repoName=GitHubPackages

archipelago.publish.github-packages.npm.registry=https://npm.pkg.github.com
archipelago.publish.github-packages.npm.registry.host=npm.pkg.github.com
archipelago.publish.github-packages.npm.scope=@<scope>
archipelago.publish.github-packages.npm.cli=pnpm
```

The plugin source never hardcodes URLs, hostnames, or scopes — it reads
everything from these properties. A consumer repo overrides the values in
its own `gradle.properties`.

### Snapshot vs release

The version string for a publish is derived from `project.version` and the
optional `githubref` Gradle property (set by CI to `${{ github.ref }}` on a
push). The same algorithm drives both Java and Node plugins; the registry's
snapshot semantics dictate whether a per-publish timestamp ends up in the
string or not.

| Mode       | `githubref`              | Maven (Java/Pulumi)         | npm (Node/React)                          |
|------------|--------------------------|-----------------------------|-------------------------------------------|
| Snapshot   | (unset)                  | `X.Y.Z-<branch>-SNAPSHOT`   | `X.Y.Z-<branch>-SNAPSHOT.<ts>`            |
| Release    | `refs/tags/vX.Y.Z`       | `X.Y.Z`                     | `X.Y.Z`                                   |

The asymmetry is deliberate. Maven's native `-SNAPSHOT` semantics plus the
`maven-publish` plugin's default `<uniqueVersion>true</uniqueVersion>` for
any version ending in `-SNAPSHOT` give per-publish uniqueness on the server
side — each publish lands in a separate `SNAPSHOT/<ts>-<build>/` directory
under the same coordinate. The displayed version string is stable.

npm has no native snapshot. The plugin therefore bakes the timestamp into
the version string itself, so each publish is a unique version. Downstream
consumers that use `*` or `^` ranges in their `package.json` will resolve to
the latest timestamp on install (this is how we simulate snapshots).
Consumers that pin a literal snapshot version (e.g.
`0.0.1-main-SNAPSHOT.1700000000000`) will not pick up subsequent publishes.

### `validatePublish`

Both publish plugins run a `validatePublish` check at the `publish` task's
`doLast` (not on `publishToMavenLocal` or other local targets). It catches
two foot-guns before any network call:

1. **Resolved version is neither `-SNAPSHOT` nor derived from a tag ref.**
   E.g. someone bumped `project.version=1.0.0` in `gradle.properties`,
   ran `publish` from a local build, and forgot the githubref. The check
   refuses: "Either bump project.version to a -SNAPSHOT, or set
   `-Pgithubref=refs/tags/vX.Y.Z` for a release."
2. **Resolved version is `-SNAPSHOT` but a tag ref is also set.** The ref
   check should have flipped the version to the tag; if it didn't, something
   is wrong upstream. The check refuses: "Inconsistent state — investigate
   before publishing."

Disable with `-Parchipelago.publish.validatePublish=false` (e.g. for an
explicit local "I really mean to publish 1.0.0" run). The check is on by
default and the published token is still required.

### `publishVersionOverride` (version pinning)

For local publishing where you want to override the version derivation
entirely (e.g. a release rehearsal at a version that isn't tagged yet), set
`publishVersionOverride`. System property wins, then root project property:

```sh
# Highest precedence — system property
./gradlew :atoll:atoll-spring-lib:publish -DpublishVersionOverride=1.0.0-rc.1

# Or in gradle.properties for a team-shared rehearsal value
# publishVersionOverride=1.0.0-rc.1
```

`publishVersionOverride` bypasses the snapshot/release branching entirely:
the publication uses the literal override value. The check still runs
`validatePublish` against the override.
