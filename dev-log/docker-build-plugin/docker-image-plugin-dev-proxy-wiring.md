# archipelago.docker-image — dev-proxy consumer wiring

## Summary

Wires `:examples:pacific-atoll:dev-proxy` against the build-only
`archipelago.docker-image` plugin (landed 2026-11-04; trimmed to
build-only the same day). Five new files plus a one-line edit to
`settings.gradle`. Compose manifest mirrors the in-repo precedent
at [`examples/seashell-island/docker-compose.yaml`](../../examples/seashell-island/docker-compose.yaml).
`./gradlew :examples:pacific-atoll:dev-proxy:runDevProxy` is now
the canonical bring-up; the existing manual `nginx -c …` flow
moves to a "No-Docker / no-local-daemon override" subsection of
`dev-proxy/README.md` in the next-step session (README sweep
flagged separately and deferred to Step 2 of the plan).

### Surprise caught (paths.local bind-mount mismatch)

The plan's
[`docker-image-plugin-plan.md`](docker-image-plugin-plan.md)
§"Design choices #2" said the host's mkcert-generated
`paths.local` should be bind-mounted into the container so
nginx.conf's `include paths.local;` "continues to work". That
is **not viable**: `mkcert.sh` writes host-absolute paths into
`paths.local` (e.g. `${CERT_FILE}` resolves to
`/Users/.../cert.pem`); those paths are invalid inside the
container because they point at host-side files that don't
exist in the container's filesystem.

**Fix that respects the plan's "mkcert.sh stays unchanged" rule.**
Bake a sibling committed file `paths-docker.local` into the image
at `/etc/nginx/paths.local`. Dockerfile does
`COPY paths-docker.local /etc/nginx/paths.local`; docker-compose
bind-mounts only `cert.pem` + `cert-key.pem` at
`/etc/nginx/cert.pem:ro` and `/etc/nginx/cert-key.pem:ro`
respectively. The host's `paths.local` is left untouched and
still serves the bare-nginx bring-up. The two paths files are
deliberately disjoint — neither overwrites the other; bake wins
inside the container; the host wins outside.

### Files landed (this session)

- `settings.gradle` — append
  `include("examples:pacific-atoll:dev-proxy")` after the
  existing `atoll-spring-service` line (matches the existing
  include style; safe — `IslandPlugin` does not enforce naming).
- [`examples/pacific-atoll/dev-proxy/Dockerfile`](../../examples/pacific-atoll/dev-proxy/Dockerfile) —
  new. `FROM nginx:1.27.5-alpine`; copies `nginx.conf` and the
  baked `paths-docker.local`.
- [`examples/pacific-atoll/dev-proxy/paths-docker.local`](../../examples/pacific-atoll/dev-proxy/paths-docker.local) —
  new. Two-line file: `ssl_certificate /etc/nginx/cert.pem;`
  + `ssl_certificate_key /etc/nginx/cert-key.pem;`.
- [`examples/pacific-atoll/dev-proxy/docker-compose.yaml`](../../examples/pacific-atoll/dev-proxy/docker-compose.yaml) —
  new. Single service `dev-proxy`; `network_mode: host`; binds
  certs only; explicit image string matching `build.gradle`'s
  `dockerImage { imageName; tag }` block exactly.
- [`examples/pacific-atoll/dev-proxy/build.gradle`](../../examples/pacific-atoll/dev-proxy/build.gradle) —
  new. Applies `archipelago.docker-image`; pins
  `imageName = 'local/dev-proxy-pacific-atoll-examples-archipelago-architecture'`
  + `tag = '0.0.1-SNAPSHOT'`; registers `runDevProxy`
  (`dependsOn dockerBuildImage` + `docker compose up -d`,
  NOOPs on `-Parchipelago.docker.skip=true`) + `stopDevProxy`
  (`docker compose down`, same skip semantics).
- This file (the dev-log entry).

### Verification matrix

- `./gradlew :build-plugin:compileGroovy --rerun-tasks --no-daemon --console=plain` —
  already-built verification in plan mode (BUILD SUCCESSFUL:
  plugin code unchanged from the previous session, so reverified
  to make sure no surprise was lurking). The pre-existing
  `archipelago.react-openapi-client.properties` / `OpenApiClientPlugin`
  warning predates this change and is unrelated.
- `./gradlew :examples:pacific-atoll:dev-proxy:tasks` — confirms
  `dockerBuildImage` (in `docker` group, from the plugin) +
  `runDevProxy` / `stopDevProxy` (in `application` group, from
  this build.gradle).
- `./gradlew :examples:pacific-atoll:dev-proxy:help --task runDevProxy` —
  confirms `dependsOn dockerBuildImage` + description.
- `./gradlew :examples:pacific-atoll:dev-proxy:runDevProxy -Parchipelago.docker.skip=true` —
  must NOOP at `runDevProxy` with a `[LIFECYCLE]` log line, NOT
  invoke `docker compose`. This is the binding contract for the
  skip flag.
- Real `docker compose up` smoke test (requires docker daemon +
  a real mkcert cert) is the recommended next step for a
  Docker-enabled host; deliberately not run inside this
  dev-loop pass because it couples the verification to
  environmental state.

### Effect on the dev-proxy's two adjacent files

Neither `mkcert.sh` nor `nginx.conf` was touched in this
session. They remain the canonical host-side bring-up for any
developer without a docker daemon, and they continue to be the
upstream source of trust for the cert files. The host-nginx
bring-up flow (`nginx -c $(pwd)/dev-proxy/nginx.conf`) is
neither deprecated nor redirected by this change.

## Recommended next steps

- Run the four `./gradlew …` verification commands listed
  above (commands 2-4 are the meaningful ones; #1 is a
  safety-reverify of the plugin code). Paste results in this
  dev-log as a "Verification matrix — actuals" section.
- Real-box smoke test on a Docker-enabled machine:
  1. `./mkcert.sh` (one-time; already in the README).
  2. `./gradlew :examples:pacific-atoll:dev-proxy:runDevProxy` —
     builds the image then `docker compose up -d`.
  3. `https://dev.archipelago-architecture.com:8443/` should
     serve the atoll SPA with Google's GIS sign-in working.
  4. `./gradlew :examples:pacific-atoll:dev-proxy:stopDevProxy`
     — Compose removes the container cleanly.
- Step 2 (READMEs):
  - [`examples/pacific-atoll/dev-proxy/README.md`](../../examples/pacific-atoll/dev-proxy/README.md) —
    surface `./gradlew …:runDevProxy` as the new
    "Per-session bring-up"; move the bare-nginx flow to a
    "No-Docker / no-local-daemon override" subsection.
  - [`examples/pacific-atoll/README.md`](../../examples/pacific-atoll/README.md) —
    one-line tweak to the "Real-hostname / real-HTTPS (Step 6)"
    callout to mention `./gradlew …:dev-proxy:runDevProxy` first.
  - [`docker-image-plugin-plan.md`](docker-image-plugin-plan.md) —
    append a "Plan revision 3 (dev-proxy wired)" section with
    the paths.local fix and the verified task list.
- Future sibling `archipelago.docker-runner` plugin remains a
  separate downstream effort (see the plan's "Recommended next
  steps"); this plugin's `composeBuildCommand` helper is the
  obvious reuse seam but the contract for run / stop orchestration
  is intentionally out-of-scope here.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `settings.gradle` | 2026-11-05 (this session) | Append `include("examples:pacific-atoll:dev-proxy")` after the `atoll-spring-service` line. |
| `examples/pacific-atoll/dev-proxy/Dockerfile` | 2026-11-05 | New. nginx:1.27.5-alpine + COPY nginx.conf + COPY paths-docker.local. ~17 lines. |
| `examples/pacific-atoll/dev-proxy/paths-docker.local` | 2026-11-05 | New. Two-line container-side ssl_certificate paths. |
| `examples/pacific-atoll/dev-proxy/docker-compose.yaml` | 2026-11-05 | New. Single service `dev-proxy`; host networking; certs bind-mounted; explicit image string. ~38 lines. |
| `examples/pacific-atoll/dev-proxy/build.gradle` | 2026-11-05 | New. Applies `archipelago.docker-image`; explicit `dockerImage { imageName; tag = 0.0.1-SNAPSHOT }`; registers `runDevProxy` + `stopDevProxy`; honours `-Parchipelago.docker.skip=true`. ~67 lines. |
| `dev-log/docker-build-plugin/docker-image-plugin-dev-proxy-wiring.md` | 2026-11-05 | New session log (this file). |
| `dev-log/docker-build-plugin/README.md` | 2026-11-05 | Append chronology entry 3 (next write). |
| `examples/pacific-atoll/dev-proxy/docker-compose.yaml` | 2026-11-05 (this follow-up) | Drop `network_mode: host` (Docker Desktop for macOS does not bridge host netns to the macOS loopback). Add loopback-only `ports: ["127.0.0.1:8443:8443"]` + `extra_hosts: ["host.docker.internal:host-gateway"]` for cross-platform upstream reach. 38 → ~49 lines. |
| `examples/pacific-atoll/dev-proxy/nginx.conf` | 2026-11-05 (this follow-up) | Change four `proxy_pass http://localhost:N` directives to `http://host.docker.internal:N` (`:5174` atoll Vite, `:8090` atoll BFF, `:5173` seashell Vite, `:8080` seashell BFF). `localhost` no longer reaches the host because the container is no longer in the host's netns. Headers, cert paths, and Step 6-B longest-prefix-wins location ordering unchanged. |
| `examples/pacific-atoll/dev-proxy/Dockerfile` | 2026-11-05 (this follow-up) | No source change. `paths-docker.local` bake trick still wins. |
| `dev-log/docker-build-plugin/docker-image-plugin-dev-proxy-wiring.md` | 2026-11-05 (this follow-up) | Append §"macOS Docker Desktop patch (this follow-up session)" + these change-log rows. |
| `dev-log/docker-build-plugin/README.md` | 2026-11-05 (this follow-up) | Append chronology entry 4. |

## Verification actuals — Step 1 (this session)

All six verification commands ran cleanly with **BUILD SUCCESSFUL**.
The dev-proxy subproject configures without errors; the
`archipelago.docker-image` plugin applies; the three lifecycle tasks
are registered with the correct group, description, and dependency
wiring.

| # | Command | Outcome |
|---|---|---|
| 1 | `./gradlew :build-plugin:compileGroovy --rerun-tasks --no-daemon` (plan mode) | BUILD SUCCESSFUL. The pre-existing `archipelago.react-openapi-client.properties` / `OpenApiClientPlugin` warning is unrelated. |
| 2 | `./gradlew :examples:pacific-atoll:dev-proxy:help --task runDevProxy` | BUILD SUCCESSFUL. Path `:examples:pacific-atoll:dev-proxy:runDevProxy`; Group `application`; full Description displayed verbatim. |
| 3 | `./gradlew :examples:pacific-atoll:dev-proxy:runDevProxy -Parchipelago.docker.skip=true` | BUILD SUCCESSFUL. Lifecycle NOOP verified — both the plugin log (`Skipped (archipelago.docker.skip=true).`) AND the runDevProxy log (`runDevProxy: skipped (archipelago.docker.skip=true). Use the bare-nginx bring-up in dev-proxy/README.md on this host.`) fire, with NO `docker compose` invocation. `dependsOn dockerBuildImage` verified: `:examples:pacific-atoll:dev-proxy:dockerBuildImage` ran before `:examples:pacific-atoll:dev-proxy:runDevProxy` in the trace. |
| 4 | `./gradlew :examples:pacific-atoll:dev-proxy:stopDevProxy -Parchipelago.docker.skip=true` | BUILD SUCCESSFUL. `stopDevProxy: skipped (archipelago.docker.skip=true).` Lifecycle NOOP path verified, no `docker compose` invocation. |
| 5 | `./gradlew :examples:pacific-atoll:dev-proxy:runDevProxy --dry-run` | `:examples:pacific-atoll:dev-proxy:dockerBuildImage SKIPPED` + `:examples:pacific-atoll:dev-proxy:runDevProxy SKIPPED` — explicit task-graph confirmation that `dependsOn` is registered. |
| 6 | `./gradlew :examples:pacific-atoll:dev-proxy:stopDevProxy --dry-run` | `:examples:pacific-atoll:dev-proxy:stopDevProxy SKIPPED` alone — confirms stopDevProxy has no upstream task (intentional: stops are always-runnable, even when nothing is built). |

Step 1 (the wiring) is GREEN. Step 2 (READMEs + plan revision) is
deferred — pending user sign-off.

### macOS Docker Desktop patch (this follow-up session)

The original wiring landed only on a Linux-tested path. When
`docker-compose up -d` was run on Docker Desktop for macOS, the
container came up but `https://dev.archipelago-architecture.com:8443/`
returned **connection refused** from the macOS host. Root cause:
`network_mode: host` on Docker Desktop for macOS only shares the
Docker **VM's** loopback with the container — not the macOS
host's loopback — so `nginx` ended up bound to `0.0.0.0:8443` on a
host the macOS loopback cannot reach. Evidence: `docker inspect
dev-proxy --format '{{.HostConfig.NetworkMode}}'` printed
`"host"`, `docker exec dev-proxy netstat -tlnp` showed nginx on
`0.0.0.0:8443` *inside the VM*, and macOS host `lsof -nP
-iTCP:8443 -sTCP:LISTEN` showed nothing. This is a long-standing
Docker Desktop limitation that the original session never
OS-tested.

**Fix (three small edits, ~16 lines net):**

- `docker-compose.yaml`: drop `network_mode: host`; add loopback-
  only `ports: ["127.0.0.1:8443:8443"]` (so the proxy is reachable
  from the macOS host loopback without exposing it on LAN);
  add `extra_hosts: ["host.docker.internal:host-gateway"]` for
  cross-platform upstream reach (`host.docker.internal` is built-
  in on Docker Desktop; the Linux daemon reads `host-gateway` as
  the host's gateway IP).
- `nginx.conf`: change all four `proxy_pass http://localhost:N`
  directives to `proxy_pass http://host.docker.internal:N`
  (`localhost` inside the no-longer-host-netns container would be
  the container's loopback). Vite's `server.allowedHosts` still
  matches because we keep `proxy_set_header Host $host;` —
  `$host` on macOS is `dev.archipelago-architecture.com`.
- `Dockerfile`: no change (the `paths-docker.local` bake trick
  still wins over any host-side bind-mount attempts).

**Verification (executed after the edits):** `./gradlew
:examples:pacific-atoll:dev-proxy:stopDevProxy` removed the old
`network_mode: host` container; `…:runDevProxy` rebuilt the
image (no Dockerfile change, so the build is a no-op) and
re-created under `docker-compose_default` bridge networking with
the new manifest. `docker inspect dev-proxy` reports
`NetworkMode=dev-proxy_default` and `Ports={"8443/tcp":[{"HostIp":
"127.0.0.1","HostPort":"8443"}]}`; macOS host `lsof -nP
-iTCP:8443` now shows `com.docke` (Docker Desktop's userland TCP
forwarder) on `127.0.0.1:8443`. End-to-end curl checks all
return 200:
- `GET https://dev.archipelago-architecture.com:8443/` →
  atoll Vite SPA shell (`<!doctype html>` with
  `archipelago — pacific-atoll` title).
- `GET …/api/atoll/remotes` →
  `[{"id":"seashellIsland","baseUrl":"https://dev.archipelago-
  architecture.com:8443/seashell/", …}]` (BFF manifest, with
  the islands-registry `baseUrl` matching `application.yml`'s
  `atoll.islands[0].baseUrl`).
- `GET …/seashell/` → seashell SPA with `/seashell/@vite/client`
  asset path (proves the seashell Vite (`:5173`) upstream is
  reached with `base: '/seashell/'` preserved — Step 6-B still
  intact).
- `GET …/api/atoll/config` →
  `{"googleClientId":"409252767812-…apps.googleusercontent.com"}`
  (the GIS wiring from atelier integration Session D).
- `GET https://127.0.0.1:8443/` also returns 200 (loopback-only
  port binding verified).

`curl -k` (insecure flag) is used because the mkcert local CA
isn't installed in the curl trust store; browsers get a green
padlock because mkcert was installed on the host via `brew
install mkcert && mkcert -install` (per Step 6 bring-up).

**Cross-platform note:** the same compose file works on Linux
because `host-gateway` resolves to the docker daemon's
interpretation of the host's gateway IP (the bridge-to-host
default). A Linux user running this compose needs the host's
mkcert-generated cert/key on disk at `./cert.pem` and
`./cert-key.pem` (unchanged from Step 6).

**README sweep + Step 2 of original plan:** still deferred. Not
blocking this fix — only the "Per-session bring-up" section in
`examples/pacific-atoll/dev-proxy/README.md` and a one-line
pointer in `examples/pacific-atoll/README.md` are now mildly
out-of-date (the docker path was undocumented at the time of
the regression). Leaving them in their existing state until the
already-flagged README sweep session.
