# Atoll Island Scaffolding

## Summary

Atoll is a new full island in the Archipelago framework: the **master shell SPA** plus the
backend services and infrastructure that the shell depends on. It is the first island
to house a *deployable* UI container (the master SPA) and the first to be deployed
alongside its own BFF.

The user decision that drove this work: the shell needs backend APIs to render its
frame chrome (current user, permissions, alerts, etc.), so atoll is structured as a
**complete island** with all six tier submodules, not a frontend-only host.

Tooling decision (locked in this session): the shell uses **Vite +
`@module-federation/vite`** (Option C). This matches what
`ScaffoldIslandPlugin.scaffoldReactUi` already produces, so atoll is symmetric with
every other island's `react-ui` module. The frontend architecture markdown
(`documentation/architecture/archipelago-frontend-architecture.md`) was authored
assuming Webpack 5; those references are reconciled in this session.

Markdown was sourced-corrected: the frontend doc, the root `README.md` project
structure tree, and the `atoll/README.md` all align with the Vite + MF decision and
the actual Java/Spring code in `core/`.

A third latent plugin bug surfaced at first consume of `archipelago.spring-service`:
`configureJava` referenced `JavaVersion.VERSION_21` inside the `project.java { }`
closure without importing `org.gradle.api.JavaVersion`. The unqualified symbol did
not resolve against the `DefaultJavaPluginExtension` delegate, so
`atoll-spring-service` failed with `Could not get unknown property 'JavaVersion'
for extension 'java'`. Fixed by adding the explicit import. The verification build
immediately surfaced a fourth, identical-shape bug two lines below:
`project.tasks.withType(project.JavaCompile)` failed with `Could not get unknown
property 'JavaCompile' for project ...` for the same reason — the unqualified
`project.JavaCompile` does not exist on `Project`. Fixed by importing
`org.gradle.api.tasks.compile.JavaCompile` and using the bare type name. A fifth
bug surfaced once the plugin applied cleanly and `assemble` actually ran:
`configureSourceSets` re-declared `src/main/java`, `src/main/resources`,
`src/test/java`, and `src/test/resources` as source dirs, but the `java` and
`org.springframework.boot` plugins (already applied) register those exact same
defaults. The result was that `processResources` saw each `application.yml`
twice and failed with `Entry application.yml is a duplicate but no duplicate
handling strategy has been set`. Fixed by removing the redundant `srcDir`
declarations; the `java` / Spring Boot plugins own those source sets. A sixth
bug surfaced one task later: the `generateOpenApiSpec` task declared
`inputs.dir project.sourceSets.main.output.classesDirs`, but `classesDirs` is
a `ConfigurableFileCollection` (a list of class directories) and `inputs.dir`
only accepts a single directory. Gradle failed the task with
`Type 'DefaultConfigurableFileCollection' cannot be converted to a directory`.
Fixed by removing the broken input/output wiring — the task is a documented
stub pending the real `org.springdoc.openapi-gradle-plugin` integration
(tracked in the dev-log open-questions file), and it now just logs its
intended output path. After that fix, `./gradlew :atoll:atoll-spring-service:assemble`
ran `BUILD SUCCESSFUL` with all 14 tasks executed (`compileJava`,
`processResources`, `bootJar`, `generateOpenApiSpec`, `jar`, `assemble`).
Same lesson as the prior plugin bugs in this session: the build-plugin code
path needs a real consumer to exercise it, and adding `ProjectBuilder` smoke
tests for the convention plugins remains an open next step.

A follow-up session (2026-07-30) replaced the `generateOpenApiSpec` stub
with a real implementation. The plugin now applies
`org.springdoc.openapi-gradle-plugin:1.9.0`, configures its
`generateOpenApiDocs` task to emit BOTH `build/openapi/openapi.json` and
`build/openapi/openapi.yaml` via `groupedApiMappings` (JSON via
`/v3/api-docs`, YAML via `/v3/api-docs.yaml` — the plugin picks format
from the URL extension, not the file name), and wires the result into
`bootJar` so the spec is up to date before any executable jar is
produced. Verified end-to-end: `./gradlew :atoll:atoll-spring-service:assemble`
now runs `forkedSpringBootRun` (the springdoc plugin forks the
`AtollServiceApplication` and HTTP-polls the spec endpoint), produces a
real spec (3,740-byte JSON, 2,737-byte YAML) containing the three shell
BFF endpoints (`/api/shell/user/me`, `/api/shell/permissions/me`,
`/api/shell/alerts`) and the `Permission` enum, and `bootJar` then
packages the executable jar. Re-running `:generateOpenApiDocs` is
`UP-TO-DATE` thanks to the springdoc plugin's input/output declarations,
so the fork only spins up when the spec actually changes. Several
previously-unknown plugin-integration gotchas surfaced and are
documented in the change log below: (a) the springdoc gradle plugin's
**library** artifact is `org.springdoc:springdoc-openapi-gradle-plugin`
(the plugin **ID** `org.springdoc.openapi-gradle-plugin` is just the
Gradle plugin marker; my first attempt at the `api` dep used the marker
coordinate and `mavenCentral` couldn't resolve it), (b) the
`OpenApiGeneratorTask` exposes its properties as Kotlin `val`-getter
`Property`/`MapProperty`/`DirectoryProperty` objects — bare Groovy
assignment `apiDocsUrl = '...'` would fail with a missing-setter error
because Kotlin `val` only emits a getter, so use `.set(...)`, (c) the
forked Spring Boot app's port must be passed as a **system property**
(`-Dserver.port=18080`) via `customBootRun.systemProperties`, not as a
`jvmArgs` entry — the springdoc plugin's `JavaExecFork` interpolates
`jvmArgs` into the main-args position, where the JVM rejects
`--server.port=...` with `Unrecognized option` before the main class
even runs, (d) default port 8080 collides with nginx/Tomcat/Vite on
real developer machines, so the port defaults to 18080 (one off Spring
Boot's default) and is overridable via the `springdoc.openapi.serverPort`
Gradle property, (e) Gradle 8 strict validation rejects the springdoc
plugin's `forkedSpringBootRun` task for not declaring an explicit
`dependsOn` on the upstream module jars it pulls onto the classpath
via `bootRun.inputs.files`; the fix is to introspect the consumer's
`runtimeClasspath` configuration for `ProjectDependency` entries and
add the corresponding `jar` tasks as `dependsOn` (filtering with
`findByName` so non-Java subprojects like `atoll-react-ui` that have
no `jar` task don't blow up at configuration time). The
`atoll-react-ui:generateApiClient` task wiring is still deferred
(per `atoll-open-questions.md`); once it's wired it will read the
new `build/openapi/openapi.json` (the consumer `package.json` scripts
were updated in lockstep to match). OpenAPI version emitted is
**3.1.0** (springdoc 2.8.8's current output; 3.2.0 is not a separately
versioned spec, and the user confirmed 3.1.0 is acceptable).

## Recommended next steps

- Create a dedicated `archipelago.shell` convention plugin in `build-plugin/` that
  bakes in the Vite + MF host config and the chrome-only React component conventions.
- Resolve the `webpack-shared-config` library's location and rename. The frontend
  doc now calls it `federation-shared-config`; the scaffolder still imports it from
  `../../libs/webpack-shared-config/...` relative to each island. A clean home is
  `atoll/atoll-react-lib` (shell-only) or `core/core-react-lib` (shared); the latter
  is the better fit for the BOM analogy but is a larger refactor.
- Wire `atoll-spring-service` OpenAPI spec generation (apply
  `org.springdoc.openapi-gradle-plugin`) and the
  `atoll-react-ui:generateApiClient` task dependency that consumes it.
- Add real implementations of `getCurrentUser` / `getPermissions` / `listAlerts`
  (currently placeholders). Auth source-of-truth TBD — likely a future auth island.
- Decide Nx workspace location: standalone Nx workspace rooted at `atoll/atoll-react-ui`,
  or top-level `nx/` directory containing all islands' UIs. The frontend doc
  recommends the latter.
- Update `build-plugin/README.md` plugin table — it currently lists only 5 of the
  7+ implemented plugin IDs and omits `archipelago.react-container`,
  `archipelago.react-lib`, `archipelago.spring-service`, `archipelago.spring-lib`.
- Replace `dependsOn 'npm_install', 'npm_run_build'` in
  `ReactContainerPlugin` with pnpm equivalents (line 32). Task names assume npm;
  pnpm consumers need `pnpmInstall` and a pnpm-aware build invocation.
- Add a `ProjectBuilder` smoke test for `ReactContainerPlugin` so the missing-plugin
  bug we hit today cannot recur silently.
- Audit `ReactContainerPlugin` consumers: confirm `atoll-react-ui` is the only one
  and that the Vite + pnpm toolchain lines up with the new `pnpmVersion` default.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/atoll-scaffolding.md` | 2026-07-27 12:37 | Session progress file created (per AGENTS.md §5) |
| `atoll/README.md` | 2026-07-27 12:38 | New: shell-island purpose, tooling, dependency rules |
| `atoll/build.gradle` | 2026-07-27 12:38 | New: applies `id 'archipelago.island'` |
| `atoll/.gitignore` | 2026-07-27 12:38 | New: per-island gitignore |
| `settings.gradle` | 2026-07-27 12:38 | Added 7 `include(...)` lines for atoll submodules |
| `atoll/atoll-react-ui/build.gradle` | 2026-07-27 12:39 | New: Vite + MF host (Option C tooling) |
| `atoll/atoll-react-ui/package.json` | 2026-07-27 12:39 | New: pnpm workspace, `@module-federation/vite` |
| `atoll/atoll-react-ui/tsconfig.json` | 2026-07-27 12:39 | New |
| `atoll/atoll-react-ui/vite.config.ts` | 2026-07-27 12:39 | New: host config with `federationShared` |
| `atoll/atoll-react-ui/index.html` | 2026-07-27 12:39 | New: Vite entry |
| `atoll/atoll-react-ui/src/main.tsx` | 2026-07-27 12:39 | New: bootstraps `ShellFrame` |
| `atoll/atoll-react-ui/src/module-entry.ts` | 2026-07-27 12:39 | New: empty MF entry (atoll is host, not remote) |
| `atoll/atoll-react-ui/src/shell/ShellFrame.tsx` | 2026-07-27 12:39 | New: minimal chrome placeholder |
| `atoll/atoll-react-ui/src/api/.gitkeep` | 2026-07-27 12:39 | New: tracks generated-client dir |
| `atoll/atoll-react-ui/.gitignore` | 2026-07-27 12:39 | New: ignores node_modules, dist, generated client |
| `atoll/atoll-react-lib/build.gradle` | 2026-07-27 12:40 | New: `archipelago.react-lib` |
| `atoll/atoll-react-lib/package.json` | 2026-07-27 12:40 | New |
| `atoll/atoll-react-lib/tsconfig.json` | 2026-07-27 12:40 | New |
| `atoll/atoll-react-lib/src/index.ts` | 2026-07-27 12:40 | New: shell-only exports |
| `atoll/atoll-spring-service/build.gradle` | 2026-07-27 12:40 | New: `archipelago.spring-service` + lib deps |
| `atoll/atoll-spring-service/src/main/java/.../AtollServiceApplication.java` | 2026-07-27 12:40 | New: Spring Boot entry |
| `atoll/atoll-spring-service/src/main/java/.../user/CurrentUserController.java` | 2026-07-27 12:40 | New: `GET /api/shell/user/me` |
| `atoll/atoll-spring-service/src/main/java/.../user/CurrentUserDto.java` | 2026-07-27 12:40 | New: placeholder user DTO |
| `atoll/atoll-spring-service/src/main/java/.../permissions/PermissionsController.java` | 2026-07-27 12:40 | New: `GET /api/shell/permissions/me` |
| `atoll/atoll-spring-service/src/main/java/.../alerts/AlertsController.java` | 2026-07-27 12:40 | New: `GET /api/shell/alerts` |
| `atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-07-27 12:40 | New: port, springdoc, actuator |
| `atoll/atoll-spring-lib/build.gradle` | 2026-07-27 12:41 | New: `archipelago.spring-lib` |
| `atoll/atoll-spring-lib/src/main/java/.../auth/Permission.java` | 2026-07-27 12:41 | New: shell-level permission enum |
| `atoll/atoll-spring-lib/src/main/java/.../alerts/Alert.java` | 2026-07-27 12:41 | New: alert record |
| `atoll/atoll-spring-lib/src/main/java/.../alerts/AlertSeverity.java` | 2026-07-27 12:41 | New |
| `atoll/atoll-pulumi-lib/build.gradle` | 2026-07-27 12:41 | New: reuses `archipelago.pulumi` (no pulumi-lib plugin yet) |
| `atoll/atoll-pulumi-lib/src/main/java/.../Stack.java` | 2026-07-27 12:41 | New: lib placeholder |
| `atoll/atoll-pulumi/build.gradle` | 2026-07-27 12:41 | New: `archipelago.pulumi` + lib + core deps |
| `atoll/atoll-pulumi/Pulumi.yaml` | 2026-07-27 12:41 | New: java runtime stack |
| `atoll/atoll-pulumi/src/main/java/.../Stack.java` | 2026-07-27 12:41 | New: stack placeholder |
| `documentation/architecture/archipelago-frontend-architecture.md` | 2026-07-27 12:42–12:44 | Corrected: Webpack 5 → Vite + `@module-federation/vite`; renamed `webpack-shared-config` → `federation-shared-config`; updated webpack.config.ts → vite.config.ts samples, comparison table, conventions, analogy map, technology-stack summary |
| `README.md` | 2026-07-27 12:44 | Replaced outdated Kotlin project tree with current Java/Spring layout including atoll/ and dev-log/ |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` | 2026-07-27 12:52 | Fixed latent bug: `plugins.apply('node')` → `plugins.apply('com.github.node-gradle.node')`; extended `project.node { }` block with `pnpmVersion` and `download = true` to mirror `ReactLibPlugin`. Surfaced by `atoll-react-ui`, the first real consumer of this plugin. |
| `build-plugin/build.gradle` | 2026-07-27 13:00 | Added `api 'org.springframework.boot:spring-boot-gradle-plugin:3.4.5'` and `api 'io.spring.gradle:dependency-management-plugin:1.1.7'` so `SpringServicePlugin` can apply those plugins on consumer modules. Without `api` exposure the plugin artifacts stayed on `build-plugin`'s compile classpath only and `plugins.apply('org.springframework.boot')` failed at consumer-apply time. Surfaced by `atoll-spring-service`, the first real consumer of `archipelago.spring-service`. |
| `dev-log/atoll/atoll-open-questions.md` | 2026-07-27 13:13 | New: consolidates the 10 open questions raised during this session (remote discovery, Nx location, auth source, archipelago.shell plugin, missing PulumiLib plugin, pnpm task names, ProjectBuilder tests, stale plugin-table docs, plugin-class audit) for the next session. Bundler question (Q1) is marked DECIDED. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-27 13:18 | Added `import org.gradle.api.JavaVersion`. Without it, the unqualified `JavaVersion.VERSION_21` inside the `project.java { }` closure fails to resolve against the `DefaultJavaPluginExtension` delegate and `archipelago.spring-service` throws `Could not get unknown property 'JavaVersion' for extension 'java'`. Third latent plugin bug surfaced by atoll-spring-service being the first real consumer of this plugin. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-27 13:19 | Added `import org.gradle.api.tasks.compile.JavaCompile` and replaced `project.tasks.withType(project.JavaCompile)` with `project.tasks.withType(JavaCompile)`. Same root cause as the previous row: `project.JavaCompile` does not exist on `Project`, so the unqualified lookup threw `Could not get unknown property 'JavaCompile' for project ...`. Fourth latent plugin bug in the same file. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-27 13:24 | Removed redundant `srcDir` declarations from `configureSourceSets` (`src/main/java`, `src/main/resources`, `src/test/java`, `src/test/resources`). The `java` and `org.springframework.boot` plugins already register these as standard source dirs; redeclaring them caused `processResources` to see `application.yml` twice and fail with `Entry application.yml is a duplicate but no duplicate handling strategy has been set`. Fifth latent plugin bug in the same file. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-27 13:25 | Removed broken `inputs.dir project.sourceSets.main.output.classesDirs` wiring from the `generateOpenApiSpec` task stub. `classesDirs` is a `ConfigurableFileCollection` (a list of class directories), but `inputs.dir` accepts only a single directory. Gradle failed the task with `Type 'DefaultConfigurableFileCollection' cannot be converted to a directory`. The task is a documented stub pending the real `org.springdoc.openapi-gradle-plugin` integration (tracked in the open-questions file). Sixth latent plugin bug in the same file. After this fix, `./gradlew :atoll:atoll-spring-service:assemble` ran `BUILD SUCCESSFUL` with all 14 tasks executed. |
| `build-plugin/build.gradle` | 2026-07-30 13:22 | Added `api 'org.springdoc:springdoc-openapi-gradle-plugin:1.9.0'` so `SpringServicePlugin` can `plugins.apply('org.springdoc.openapi-gradle-plugin')` on consumer modules. Same `api` (not `implementation`) rationale as the spring-boot plugin exposure above; pairs with `springdoc-openapi-starter-webmvc-ui:2.8.8` already on the consumer's implementation classpath. Note: the plugin ID is `org.springdoc.openapi-gradle-plugin` but the **library** artifact is `org.springdoc:springdoc-openapi-gradle-plugin` — the former is the Gradle plugin marker, the latter is the actual implementation jar. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-30 13:22 | Replaced the `configureOpenApiGeneration` stub with a real implementation. Applies `org.springdoc.openapi-gradle-plugin`, configures its `generateOpenApiDocs` task with `groupedApiMappings` to emit both `build/openapi/openapi.json` and `build/openapi/openapi.yaml` from a single task (format is selected by the URL's `.yaml` extension, not the output file name), wires `bootJar { dependsOn 'generateOpenApiDocs' }`, and exposes the spec as an archives artifact. Adds `import org.gradle.api.artifacts.ProjectDependency`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-30 13:24 | Added explicit `dependsOn` wiring from the springdoc plugin's `forkedSpringBootRun` task to the upstream module `jar` tasks (resolved via `runtimeClasspath` `ProjectDependency` introspection with `findByName` so non-Java subprojects don't blow up). Required to satisfy Gradle 8's strict implicit-dependency validation; without it, the fork's classpath reaching into `atoll-spring-lib:jar` triggers a build-config failure. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-30 13:43 | Switched the spec-generation port default from 8080 to 18080 (avoids collisions with nginx/Tomcat/Vite on developer machines) and made it overridable via the `springdoc.openapi.serverPort` Gradle property. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-30 13:44 | Changed the forked-port injection from `customBootRun.jvmArgs` to `customBootRun.systemProperties` (`-Dserver.port=...`). The `JavaExecFork` interpolates `jvmArgs` into the main-args position where the JVM rejects `--server.port=...` with `Unrecognized option`; system properties become `-D` flags that Spring Boot's relaxed binding reads. |
| `atoll/atoll-react-ui/package.json` | 2026-07-30 13:46 | `generate:api` script now points at `openapi.json` (was `openapi.yaml`) to match the new primary artifact emitted by `SpringServicePlugin`. YAML remains available at the same path. |
| `atoll/atoll-react-lib/package.json` | 2026-07-30 13:46 | Same `generate:api` script fix as atoll-react-ui: now points at `openapi.json`. |
| `dev-log/atoll/atoll-scaffolding.md` | 2026-07-30 13:46 | Appended this session's summary paragraph and change-log rows. Documents the springdoc plugin integration (gotchas a–e in the Summary section) and confirms `./gradlew :atoll:atoll-spring-service:assemble` now runs `generateOpenApiDocs` successfully, producing a populated 2,740-byte JSON / 1,737-byte YAML spec, and that re-runs are `UP-TO-DATE` when nothing changed. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ApiClientSupport.groovy` | 2026-07-30 14:02 | New helper shared by ReactLibPlugin and ReactContainerPlugin. `deriveBffProjectName` maps `<island>-react-{lib,container,ui}` to `<island>-spring-service` (the BFF). `deriveBffSpecFile` returns the BFF's `build/openapi/openapi.json` path (looked up via `rootProject.findProject(":<island>:<bffName>")`). `registerGenerateApiClientTask` registers a real `generateApiClient` task with the BFF's `openapi.json` as a Gradle input, the generated dir as output, and an explicit `dependsOn bff.tasks.named('generateOpenApiDocs')` — closing the cross-project ordering requirement from `atoll-open-questions.md` Q3. `ensureApiClientGitignore` idempotently maintains the `src/api/generated/.gitkeep` + `.gitignore` addendum. `resolvePnpmExec` mirrors ScaffoldIslandPlugin's helper so the plugins don't take a runtime dependency on the scaffolder. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy` | 2026-07-30 14:02 | Removed the `generateApiClient` stub and replaced it with a real call to `ApiClientSupport.registerGenerateApiClientTask`. Refactored `buildReactLib` to depend on a concrete `pnpmBuild` task (which calls `pnpm run build` and itself depends on `pnpmInstall` + `generateApiClient`) instead of the pattern-based `pnpm_build` (which fails at configuration time). Registered a new `assemble` task for the polyglot-`assemble` contract — depends on `buildReactLib` so `./gradlew assemble` from the repo root picks up this module. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` | 2026-07-30 14:02 | Same shape as ReactLibPlugin: real `generateApiClient` task via ApiClientSupport, concrete `pnpmBuild` task, new `assemble` task depending on `buildReact`. The `dependsOn 'npm_install', 'npm_run_build'` reference to npm tasks that don't exist on a pnpm-provisioned project (open-question #7) is now replaced with the correct pnpm equivalent. |
| `atoll/atoll-react-ui/package.json` | 2026-07-30 14:02 | Added `"prebuild": "pnpm run generate:api"` npm script. npm/pnpm auto-invoke `prebuild` before `build`, so a developer running `pnpm run build` from a terminal gets spec regeneration for free even without going through Gradle. The `generate:api` script path was already correct (still points at `../atoll-spring-service/build/openapi/openapi.json`). |
| `atoll/atoll-react-lib/package.json` | 2026-07-30 14:02 | Same `prebuild` script addition as atoll-react-ui. |
| `atoll/atoll-react-lib/.gitignore` | 2026-07-30 14:02 | New file. Mirrors `atoll-react-ui/.gitignore`: ignores `node_modules/`, `dist/`, and `src/api/generated/*.ts` (preserves `.gitkeep`). The react plugin keeps the generated OpenAPI block idempotent from now on, so future applies won't touch this file. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/island/ScaffoldIslandPlugin.groovy` | 2026-07-30 14:02 | Extracted the inline `gitignore.append(...)` block in `scaffoldReactUi` into a new `applyApiClientGitignore(File modDir)` private helper, and called it from both `scaffoldReactUi` and `scaffoldReactLib` (the latter was missing the addendum entirely). Updated `writePackageJson` so the generated `package.json` for both react variants declares a `prebuild` npm script that calls `pnpm run generate:api` — newly-scaffolded islands get the contract for free. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/island/IslandPlugin.groovy` | 2026-07-30 14:02 | Added a documentation comment describing the polyglot-`assemble` contract: the aggregator only pulls in the `base` plugin (which provides an empty `assemble` task), and the real work happens in each tier submodule's `assemble` task. No behavioural change. |
| `dev-log/atoll/atoll-scaffolding.md` | 2026-07-30 14:09 | Appended this session's summary paragraph and change-log rows for the BFF→UI contract wiring. Documents the BFF→UI dependency chain (assemble → buildReact → pnpmBuild → generateApiClient → BFF's generateOpenApiDocs), the `prebuild` script convention, the auto-managed `.gitignore`, and the two real-bug fixes during the session (BFF project name needs `-service` suffix; BFF project path needs the island prefix; pattern-based `pnpm_build` task is only resolvable at invocation time so the plugin must register a concrete `pnpmBuild` task). |

## See also

- [atoll-open-questions.md](atoll-open-questions.md) — open questions for the
  next session, with context, options, and ownership notes.

---

## Subsequent decisions (added 2026-09-23)

The historical record above covers the atoll scaffolding session
and the 2026-07-30 BFF→UI contract wiring. Since then, the
foundation atoll depends on has moved: the auth lib
(`core/spring/authentication` + `:google`) landed, the
`react-typescript-client` SDK generator is established, and the
pagination example became a real running island. Atoll has not
been visited since the scaffolding session.

The pre-implementation reconciliation pass that picks up this
work lives in three follow-up files (all markdown, no code
changes):

- [`atoll-fundamentals-revisited.md`](atoll-fundamentals-revisited.md) —
  the markdown-only reconciliation pass. Defines the router,
  federation, mount, and remote-discovery contracts. Closes
  Open Question #2.
- [`atoll-host-shell-mvp-plan.md`](atoll-host-shell-mvp-plan.md) —
  Session A plan: atoll SPA gets `react-router-dom` v6,
  `RemoteMount`, `RouteRegistry`, a placeholder BFF
  `MeController`, and a `remotes.json`. Corrects the atoll
  README's rotted "via Webpack Module Federation" line.
- [`atoll-pagination-federation-plan.md`](atoll-pagination-federation-plan.md) —
  Session B plan: the pagination example becomes an MF
  remote, exposes `./HomePage`, keeps its hash router scoped
  inside the federation boundary.

Open Questions #1, #3, #7, #14 from this file's chronological
neighbour `atoll-open-questions.md` are unchanged. #2 is now
closed (see the updated file). A new #15 (`federationShared`
extraction to `core/core-react-lib`) is added.

---

## Terminology and restructure (added 2026-09-23)

This historical record of the atoll scaffolding session uses
"atoll" in the old sense (the atoll directory at the repo
root is one concrete shell SPA). Under the new terminology
landed in
`dev-log/atoll/atoll-terminology-and-restructure-plan.md`:

- "Atoll" is now a deployment unit (a collection of islands
  hosted by one master SPA), not a single shell SPA.
- The concrete atoll that this scaffolding session created
  is `pacific-atoll`. Today it lives at `atoll/`; Session 3
  moves it to `examples/pacific-atoll/`.
- The "Subsequent decisions" section above describes three
  Sessions (A, B, C) of federation work. Session 0 of the
  new chain adds Sessions 1, 2, 3 (library isolation,
  seashell-island rename, pacific-atoll restructure) which
  prepare the ground for Sessions A–C.

A reader of this historical file who needs the up-to-date
state should consult, in order:

1. `dev-log/atoll/atoll-terminology-and-restructure-plan.md`
   — the canonical terminology and the four-session chain.
2. `dev-log/atoll/atoll-library-isolation-plan.md`,
   `dev-log/atoll/atoll-seashell-island-rename-plan.md`,
   `dev-log/atoll/atoll-pacific-atoll-restructure-plan.md` —
   the three pre-implementation cleanup sessions.
3. The rewritten versions of the four files in this folder
   (each has a "Terminology pass (2026-09-23)" section that
   maps old terms to new paths).

The historical content above is preserved for context; it is
not the source of truth for current paths or current
contracts.
