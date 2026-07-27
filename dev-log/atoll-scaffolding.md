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

## Recommended next steps

- Create a dedicated `archipelago.shell` convention plugin in `build-plugin/` that
  bakes in the Vite + MF host config and the chrome-only React component conventions.
- Add a missing `archipelago.pulumi-lib` plugin (today only `archipelago.pulumi`
  exists; `atoll-pulumi-lib` and the documented `archipelago/pulumi-lib` tier
  currently reuse `archipelago/pulumi`).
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
| `dev-log/atoll-scaffolding.md` | 2026-07-27 12:37 | Session progress file created (per AGENTS.md §5) |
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
| `dev-log/atoll-open-questions.md` | 2026-07-27 13:13 | New: consolidates the 10 open questions raised during this session (remote discovery, Nx location, auth source, archipelago.shell plugin, missing PulumiLib plugin, pnpm task names, ProjectBuilder tests, stale plugin-table docs, plugin-class audit) for the next session. Bundler question (Q1) is marked DECIDED. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-27 13:18 | Added `import org.gradle.api.JavaVersion`. Without it, the unqualified `JavaVersion.VERSION_21` inside the `project.java { }` closure fails to resolve against the `DefaultJavaPluginExtension` delegate and `archipelago.spring-service` throws `Could not get unknown property 'JavaVersion' for extension 'java'`. Third latent plugin bug surfaced by atoll-spring-service being the first real consumer of this plugin. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-27 13:19 | Added `import org.gradle.api.tasks.compile.JavaCompile` and replaced `project.tasks.withType(project.JavaCompile)` with `project.tasks.withType(JavaCompile)`. Same root cause as the previous row: `project.JavaCompile` does not exist on `Project`, so the unqualified lookup threw `Could not get unknown property 'JavaCompile' for project ...`. Fourth latent plugin bug in the same file. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-27 13:24 | Removed redundant `srcDir` declarations from `configureSourceSets` (`src/main/java`, `src/main/resources`, `src/test/java`, `src/test/resources`). The `java` and `org.springframework.boot` plugins already register these as standard source dirs; redeclaring them caused `processResources` to see `application.yml` twice and fail with `Entry application.yml is a duplicate but no duplicate handling strategy has been set`. Fifth latent plugin bug in the same file. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-07-27 13:25 | Removed broken `inputs.dir project.sourceSets.main.output.classesDirs` wiring from the `generateOpenApiSpec` task stub. `classesDirs` is a `ConfigurableFileCollection` (a list of class directories), but `inputs.dir` accepts only a single directory. Gradle failed the task with `Type 'DefaultConfigurableFileCollection' cannot be converted to a directory`. The task is a documented stub pending the real `org.springdoc.openapi-gradle-plugin` integration (tracked in the open-questions file). Sixth latent plugin bug in the same file. After this fix, `./gradlew :atoll:atoll-spring-service:assemble` ran `BUILD SUCCESSFUL` with all 14 tasks executed. |

## See also

- [atoll-open-questions.md](atoll-open-questions.md) — open questions for the
  next session, with context, options, and ownership notes.
