# archipelago.docker-image plugin + dev-proxy containerization — plan-only session

## Summary

This session produced a plan only — no plugin code, no
Dockerfile, no Gradle wiring landed. The plan covers two
deliverables:

1. A new `archipelago.docker-image` Gradle plugin under
   `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/`
   that wraps `docker build` + `docker run` behind a single
   Gradle task so consumers don't need a hand-installed nginx
   (or any other process-supervision binary) — `docker` itself
   is the only host requirement.
2. A new `examples/pacific-atoll/dev-proxy/build.gradle`
   that applies that plugin, plus a co-located `Dockerfile`,
   so today's manual `nginx -c …` bring-up becomes
   `./gradlew runDevProxy`.

**Rationale.** Today every developer who wants the
pacific-atoll Google-OAuth dev loop has to
`brew install nginx` + `mkcert -install` locally. The
dev-proxy is the only consumer-facing piece of nginx.
Containerizing it removes one hand-installed binary per
developer without changing the dev loop substantively.
mkcert still runs on the host (cert is per-machine +
locally-trusted); only nginx goes into the box.

**Boundary.** No service-image publishing (ECR/GHCR)
work in this session.
`dev-log/atoll/atoll-open-questions.md` §11 documents
the deferred task of an `archipelago.publish-container-*`
plugin for the spring-service / react-container tiers —
that's a separate, upstream-of-this effort and is not
unblocked here. The plugin in scope is local-build +
local-run only.

### Design choices (locked in this session)

1. **Plugin ID / folder.**
   `archipelago.docker-image` lives at
   `com.archipelago.plugins.dockerimage.DockerImagePlugin`,
   shaped like `archipelago.publish-github-packages-*`
   (feature-scoped, namespaced under "docker"). Build-plugin
   is already wired with `gradlePlugin { plugins { … } }`;
   we add one matching `dockerImagePlugin { … }` block + a
   `META-INF/gradle-plugins/archipelago.docker-image.properties`
   descriptor for the published-Maven-artifact consumer path.
2. **Cert strategy inside the container.**
   **Bind-mount, do not bake.** The image holds only
   `nginx:1.27.5-alpine` + the `nginx.conf` from
   `examples/pacific-atoll/dev-proxy/`. The per-machine
   `cert.pem` / `cert-key.pem` / `paths.local` (all
   gitignored) are bind-mounted into `/etc/nginx/` at
   `docker run`. `mkcert.sh` stays unchanged on the host;
   `paths.local`'s include inside `nginx.conf` continues to
   work because `/etc/nginx/paths.local` is mounted from the
   host file.

3. **DSL shape.** Single `dockerImage { … }` extension
   block per project. **Build-only** by user's explicit choice:
   registers the single `dockerBuildImage` task. Run/stop
   orchestration (`docker run -d …`, `docker rm -f …`) is
   deferred to consumers (Compose manifest, wrapper script,
   or a future sibling `archipelago.docker-runner` plugin).
   Honours `-Parchipelago.docker.skip=true` for CI / no-Docker
   hosts.
4. **dev-proxy becomes a Gradle subproject.** Add
   `include("examples:pacific-atoll:dev-proxy")` to root
   `settings.gradle`. Bring-up becomes
   `./gradlew :examples:pacific-atoll:dev-proxy:runDevProxy`,
   matching the `atoll-react-ui` / `atoll-spring-service`
   pattern. `runDevProxy` is a thin alias
   `tasks.register('runDevProxy') { dependsOn
   'dockerBuildAndRun' }` so the README's wording survives.
5. **First-consumer scope.** Only
   `examples:pacific-atoll/dev-proxy` in this scope. No
   back-port to `archipelago.spring-service` /
   `archipelago.react-container` (deferred; see open-question
   §11 upstream).

## Constraints extracted

- **`build-plugin/`** — Groovy 4.0.23 / JDK 21 /
  `java-gradle-plugin`. Plugins live under
  `build-plugin/src/main/groovy/com/archipelago/plugins/<folder>/<Name>Plugin.groovy`.
  Property-driven DSL is house style; never hardcode a URL,
  host, or credential — mirror pattern at
  `archipelago.publish.github-packages.*`.
- **`core/`** — untouched. The plugin is purely
  build-tool infrastructure; no module-level cross-tiers
  need to land.
- **`examples/`** — "must not add new framework
  conventions; may add libraries or dependencies that the
  example needs." dev-proxy adopting
  `archipelago.docker-image` is consumer-only adoption
  (consumes a plugin already under `build-plugin/`), so
  permissible.
- **`examples/pacific-atoll/dev-proxy/`** — already a
  self-contained framework-Dep-free module. Adding
  `build.gradle` + `Dockerfile` keeps it that way: the
  Dockerfile only `COPY`s `nginx.conf` from the same dir;
  no framework code enters the image.
- **`documentation/architecture/fundamentals.md`** —
  framework values (Modularity over monolithic; Functional
  organization; no per-team hardcoding) all support the
  proposed shape. No new deviations.

## READMEs scanned

- `/` — `README.md` (full), `AGENTS.md` (full)
- `dev-log/` — `README.md` (full)
- `dev-log/authentication/` — `README.md` (full),
  `atoll-integration-step6-dev-hostname-via-nginx-and-hosts-file.md`
  (full)
- `examples/` — `README.md` (full)
- `examples/pacific-atoll/` — `README.md` (full)
- `examples/pacific-atoll/dev-proxy/` — `README.md` (full)
- `examples/seashell-island/` — `README.md` §"Local
  Postgres (docker compose)" + §"Running the integration
  tests"
- `documentation/architecture/` — `fundamentals.md`
  (full 768 lines); `patterns.md` §"Library Publishing"
  + §"PublishUtils"
- `build-plugin/` — `README.md` (full), `build.gradle`
  (full), `settings.gradle` (full)
- `build-plugin/src/main/groovy/com/archipelago/plugins/` —
  `pulumi/PulumiPlugin.groovy`, `island/IslandPlugin.groovy`,
  `git/GitSupport.groovy`, `shell/ShellUtils.groovy`,
  `react/ReactContainerPlugin.groovy`, `SamplePlugin.groovy`

No tool output above 100,000 chars; no truncation. No
files were modified above 16 KB in a single tool call.

## Planned Changes (deferred to the next session)

### New files — `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/`

- `DockerImagePlugin.groovy` — `Plugin<Project>`. Registers
  the `dockerImage { … }` extension + four tasks. Uses
  `ShellUtils.executeCommand` so output flows through
  Gradle. Detects missing `docker` binary via
  `ShellUtils.getExecutableOnPath("docker")` and throws a
  task-time `UserInstallableError` ("Install Docker
  Desktop and ensure the daemon is running.") instead of
  raw `command not found`.
- `DockerImageExtension.groovy` — typed POGO Groovy.
  Fields: `dockerfile` (File, default `./Dockerfile`),
  `imageName` (String, default
  `PublishUtils.determineDockerImageName(project)`),
  `tag` (String, default `project.version`), `buildContext`
  (File, default `project.projectDir`), `buildArgs`
  (List<String>, default `[]`), `runPorts` (List<String>,
  e.g. `["8443:8443"]`), `runVolumeMounts` (List<String>,
  default `[]`, e.g.
  `["$projectDir/paths.local:/etc/nginx/paths.local:ro"]`),
  `containerName` (String, default
  `"${rootProject.name}-${project.name}".replace(':', '-')`),
  `networkMode` (String, default `null`). Getters validate
  non-null on read in `apply()`. Plan hazard: Docker
  rejects relative paths in `-v` — the plugin must
  `.canonicalPath` on each `runVolumeMounts` entry before
  composing `docker run`.
- `DockerImageSupport.groovy` — three static helpers:
  `isDockerAvailable(File)` (returns true iff both
  `which docker` succeeds AND `docker info` exits 0),
  `imageExistsLocally(imageName, tag)`,
  `composeRunCommand(extension)`. Single place to swap
  the shell later for a remote-buildkit backend if needed.

### New file — `build-plugin/src/main/resources/META-INF/gradle-plugins/archipelago.docker-image.properties`

Single line
`implementation-class=com.archipelago.plugins.dockerimage.DockerImagePlugin`.
Required when build-plugin is consumed as a published
Maven artifact (external consumer repos); composite-build
fast path in root `settings.gradle` doesn't use it, but
every other plugin in `build-plugin/README.md` references
both paths.

> **Plan revision (impl session):** `java-gradle-plugin`
> is already applied in `build-plugin/build.gradle` (line 5)
> and **auto-generates** `META-INF/gradle-plugins/<plugin-id>.properties`
> from the `gradlePlugin { plugins { … } }` block at `jar`-time.
> The hand-written descriptor would conflict
> (`Duplicate specification of plugin descriptor for …`); we
> rely on the auto-generated descriptor and skip the
> explicit file. Update the README row + `gradlePlugin` block
> accordingly. No file landed under `src/main/resources/META-INF/…`.

> **Plan revision 2 (build-only revision):** User asked to
> drop the `docker run` half entirely from this plugin — the
> plugin registers **only** `dockerBuildImage`. The four-task
> shape documented in §"Planned Changes > New files — dockerimage/"
> is reduced to one (`dockerBuildImage` only). Run/stop
> orchestration is now a consumer-side concern (Compose, a
> future sibling plugin, or a wrapper script).
> `DockerImageExtension` drops `runPorts` / `runVolumeMounts` /
> `runArgs` / `containerName` / `networkMode`; `DockerImageSupport`
> drops `imageExistsLocally` / `composeRunCommand` /
> `composeRemoveCommand`. The dev-proxy's runDevProxy / stopDevProxy
> wiring is replaced with whatever path the next consumer session
> chooses.

### Updated — `build-plugin/build.gradle`

Add one `gradlePlugin { dockerImagePlugin { id =
"archipelago.docker-image"; implementationClass =
"com.archipelago.plugins.dockerimage.DockerImagePlugin" } }`
block, slotted next to existing `pulumiPlugin` /
`islandPlugin`. No new dependencies; plugin code uses
already-present `commons-lang3` + Gradle API.

### Updated — `build-plugin/README.md`

Add a row to the "Archipelago Module Type Plugins"
table:

| `archipelago.docker-image` | Generic `docker build`/`docker run` wrapper for consumer modules that ship their own `Dockerfile` (dev-proxy; future service-image publishing) | No |

One short paragraph under "What These Plugins
Standardize" describing the four tasks + DSL + the
per-consumer Dockerfile contract.

### New files — `examples/pacific-atoll/dev-proxy/`

- `Dockerfile` — `FROM nginx:1.27.5-alpine` + `COPY
  nginx.conf /etc/nginx/nginx.conf`. Six lines total. Does
  **not** COPY certs or `paths.local`; both bind-mounted at
  `docker run`.
- `build.gradle` —
  ```groovy
  plugins {
      id 'archipelago.docker-image'
  }
  dockerImage {
      imageName      = "${rootProject.name}-dev-proxy"
      tag            = 'dev'
      runPorts       = ['8443:8443']
      runVolumeMounts = [
          "${projectDir}/paths.local:/etc/nginx/paths.local:ro",
          "${projectDir}/cert.pem:/etc/nginx/cert.pem:ro",
          "${projectDir}/cert-key.pem:/etc/nginx/cert-key.pem:ro"
      ]
      containerName  = 'pacific-atoll-dev-proxy'
  }
  tasks.register('runDevProxy') {
      group = 'application'
      description = 'Build + run the pacific-atoll dev proxy. Replaces manual `nginx -c …`.'
      dependsOn 'dockerBuildAndRun'
  }
  tasks.register('stopDevProxy') {
      group = 'application'
      description = 'Stop the pacific-atoll dev proxy container.'
      dependsOn 'dockerStop'
  }
  ```

### Updated — `examples/pacific-atoll/dev-proxy/.gitignore`

Add defensive `build/` catch-all (Gradle wrapper output
dir if the consumer runs `./gradlew` in this subdir).
Keep existing `cert.pem` / `cert-key.pem` / `paths.local`
ignores intact.

### Updated — `examples/pacific-atoll/dev-proxy/README.md`

- "Per-session bring-up" § rewritten to use
  `./gradlew runDevProxy` / `./gradlew stopDevProxy`.
- "Why this exists" § gets a one-line update: "If Docker
  is available, prefer the Gradle wrapper (below); the
  hand-installed nginx path is kept for hosts where Docker
  isn't practical but mkcert is."
- "No-Docker local override" subsection keeps the
  existing `nginx -t -c …` / `nginx -c …` /
  `nginx -c … -s stop` commands for CI / locked-down-
  workstation users.
- "Required GCP-side edit" + URL table remain unchanged.

### Updated — `examples/pacific-atoll/atoll-react-ui/README.md` & `examples/pacific-atoll/README.md`

One-line cross-link pointing at
`dev-proxy/README.md` §"Per-session bring-up" for the
canonical Docker flow; the bare-nginx path remains
documented inside the proxy README's "No-Docker local
override" subsection.

### Updated — `settings.gradle` (root)

Add one include line:
`include("examples:pacific-atoll:dev-proxy")`. Match the
`examples:pacific-atoll:atoll-react-ui` /
`examples:pacific-atoll:atoll-spring-service` lines'
style.

### Updated — `dev-log/README.md` (top-level)

Add `docker-build-plugin/` to the "Subfolders" bullet
list with a one-liner: "`docker-build-plugin/` —
`archipelago.docker-image` Gradle plugin + dev-proxy
containerization (initial plan; implementation
deferred)."

### New files — `dev-log/docker-build-plugin/`

- `README.md` — Subfolder chronology (sibling of this
  file).
- `docker-image-plugin-plan.md` — THIS FILE.

### New file — `build-plugin/src/test/groovy/com/archipelago/plugins/dockerimage/DockerImagePluginTest.groovy`

JUnit 4 test (build-plugin already declares junit 4.12 as
`testImplementation`). Coverage:
- DSL defaults resolve to expected paths.
- Validation rejects a missing `dockerfile` field.
- `imageName` resolves via
  `PublishUtils.determineDockerImageName` and matches the
  precedent in `ReactContainerPlugin.dockerImageName`.
- `runVolumeMounts` paths are absolutized before
  `docker run`.

## Recommended next steps

- **Implement the plugin.** Start with the smallest
  slice: `DockerImageExtension.groovy` +
  `DockerImageSupport.groovy`, then a single
  `dockerBuildImage` task that runs `docker build -t …`.
  Layer `dockerRunImage` / `dockerBuildAndRun` /
  `dockerStop` on top after the build task verifies green
  on dev-proxy.
- **End-to-end smoke test** on a Docker daemon. Verify
  `./gradlew :examples:pacific-atoll:dev-proxy:runDevProxy`
  builds the image, starts the container, and that
  `https://dev.archipelago-architecture.com:8443/` still
  serves the atoll SPA with Google's GIS sign-in working.
  `google-oauth-test-plan.md` already covers the
  Google-side validation; cross-link from there.
- **Confirm on a fresh box.** Find a teammate without
  nginx installed (or temporarily
  `mv /opt/homebrew/bin/nginx` aside) and confirm the
  bring-up recipe works on a Docker-only install.
- **Back-port candidate (later).** Replace
  `examples/seashell-island/docker-compose.yaml`'s
  manual `docker compose up -d` Postgres bring-up with a
  sibling `archipelago.docker-image` consumer
  (Postgres-image variant). Out of scope here, but a
  natural next adoption.
- **Later still.** `archipelago.publish-container-ecr` /
  `archipelago.publish-container-ghcr` to unblock the
  deferred §11 of `dev-log/atoll/atoll-open-questions.md`.
  Independent of this plugin (uses the same `imageName` /
  `PublishUtils.determineDockerImageName` extension
  point), so costs are contained.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/docker-build-plugin/README.md` | 2026-11-04 18:50 | New subfolder chronology (sibling of this file). |
| `dev-log/docker-build-plugin/docker-image-plugin-plan.md` | 2026-11-04 18:50 | New session log: scope, constraints, READMEs scanned, planned changes, recommended next steps. No code in this session — implementation deferred. |
| `dev-log/README.md` | 2026-11-04 18:50 | Add one bullet under "Subfolders" for `docker-build-plugin/`. |
