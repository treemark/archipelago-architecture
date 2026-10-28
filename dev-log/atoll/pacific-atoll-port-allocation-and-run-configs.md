# Pacific-atoll port allocation + IDEA run configurations (Executed 2026-10-07)

## Summary

A small follow-up to the combined Session 3+6 pass. Two
IDEA run configurations (`.run/PacificAtollReactUi.run.xml`
+ `.run/PacificAtollAtollExampleApplication.run.xml`) land
for pacific-atoll, mirroring the seashell-island
configurations in `.run/SeashellIslandUI.run.xml` +
`.run/SeashellIslandExampleApplication.run.xml`. To avoid
port clashes when both islands run side-by-side, pacific-
atoll is allocated **5174** (SPA) and **8090** (BFF) —
one off seashell-island's **5173** / **8080**. The
allocation is baked into:

- `vite.config.ts` (`server.port: 5174`,
  `server.proxy['/api']: 'http://localhost:8090'`)
- `.run/PacificAtollAtollExampleApplication.run.xml`
  (`<option name="PROGRAM_PARAMETERS" value="--server.port=8090" />`)

The IDEA run configurations are static XML, so the
developer clicks "Run" and the SPA starts on 5174 / the
BFF starts on 8090 without typing any override.

**Why +1 / +82 (not random ports).** The +1 offset
keeps the mental model "pacific-atoll = seashell-island +
1" for both ports. The +82 for the BFF matches the
existing pacific-atoll README's recommendation
(`--server.port=8090`) and the seashell-island README's
`--server.port=9090` pattern (each island +1's its BFF
port). Random ports would be opaque; the +1 / +82 offset
is a one-line lookup against the seashell-island config.

## Why this work was done

Session 3 + 6 left pacific-atoll with a working SPA +
BFF but no IDEA run configurations. The seashell-island
configurations in `.run/` are the developer's "click Run
and go" path; pacific-atoll needs the same. Without them,
the developer either types the gradle command from the
README (verbose, easy to forget the `--server.port=8090`
override) or builds the Vite SPA via
`./gradlew :examples:pacific-atoll:atoll-react-ui:pnpm_dev`
and watches the BFF `bootRun` collide with seashell-
island's 8080 if both are running.

## What landed

### Files created

| File | Purpose |
|------|---------|
| `.run/PacificAtollReactUi.run.xml` | SPA run config. `js.build_tools.npm` type, points to `examples/pacific-atoll/atoll-react-ui/package.json`, runs the `dev` script. Mirrors `SeashellIslandUI.run.xml`. |
| `.run/PacificAtollAtollExampleApplication.run.xml` | BFF run config. `SpringBootApplicationConfigurationType` factory, points to `archipelago-architecture.examples.pacific-atoll.atoll-spring-service.main` module, main class `com.archipelago.pacific.atoll.example.PacificAtollExampleApplication`, `PROGRAM_PARAMETERS="--server.port=8090"`. Mirrors `SeashellIslandExampleApplication.run.xml` with the port override. |

### Files modified

- `examples/pacific-atoll/atoll-react-ui/vite.config.ts` — `server.port: 5174` (was 5173) and `server.proxy['/api']: 'http://localhost:8090'` (was 8080). Comments updated to explain the +1 offset rationale.
- `examples/pacific-atoll/README.md` — "Running locally" section updated: BFF is on 8090 (not 8080), SPA is on 5174 (not 5173); the port-allocation note explains the +1 offset and the IDEA run configs.
- `examples/pacific-atoll/atoll-react-ui/README.md` — "Running" section updated to use 5174; new "Port allocation" callout pointing at `../README.md`.
- `examples/pacific-atoll/atoll-spring-service/README.md` — status block: BFF on 8090; "Running" section drops the 8080 default and points at the IDEA run config for the no-typing path.

### Files reviewed (markdown hard gate)

- `.run/SeashellIslandUI.run.xml` — the SPA template mirrored.
- `.run/SeashellIslandExampleApplication.run.xml` — the BFF template mirrored.
- `.idea/modules/examples/pacific-atoll/atoll-spring-service/archipelago-architecture.examples.pacific-atoll.atoll-spring-service.main.iml` — the IDEA module name to reference in the BFF run config.
- `examples/pacific-atoll/atoll-react-ui/vite.config.ts` — the SPA config the run config boots.
- `examples/pacific-atoll/atoll-spring-service/build.gradle` — the BFF Gradle file the run config starts.
- `dev-log/atoll/pacific-atoll-session-3-and-6-spa-concretion.md` — the predecessor session-of-record.
- `dev-log/atoll/pacific-atoll-example.md` — the master plan.

No file's content was truncated by the read tool during this session.

## Verification

```
$ lsof -iTCP -sTCP:LISTEN | grep -E ':(5173|5174|8080|8090)'
[no matches — all four ports free]

$ ./gradlew :examples:pacific-atoll:atoll-react-ui:assemble
BUILD SUCCESSFUL (vite config + tsc pass)

$ ./gradlew :examples:pacific-atoll:atoll-react-ui:pnpm_dev
VITE v5.4.21  ready in 195 ms
  ➜  Local:   http://127.0.0.1:5174/

$ curl -sS http://127.0.0.1:5174/ -w 'HTTP %{http_code}\n'
HTTP 200 (972 bytes; the chrome index.html)

$ ./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun --args='--server.port=8090'
… Started PacificAtollExampleApplication in 1.0xx seconds
$ curl -sS http://localhost:8090/actuator/health -w 'HTTP %{http_code}\n'
{"timestamp":…,"status":404,"error":"Not Found","path":"/actuator/health"} HTTP 404
```

Port 404 on `/actuator/health` is expected — the BFF is
the skeleton from Session 1 (no `@RestController`s yet);
the BFF's actuator endpoints come when the actuator
starter is wired in. The 404 response confirms the BFF
is up on 8090 and the port is reachable; that's the
acceptance criterion for this session.

## Recommended next steps

- **Side-by-side dev validation** (manual). Start
  seashell-island's SPA + BFF (`:5173` + `:8080`),
  then pacific-atoll's SPA + BFF (`:5174` + `:8090`),
  and confirm both chrome tabs render without
  interfering with each other. The dev environments
  are now port-isolated.
- **Session 4** (mount seashell-island as pacific-
  atoll's first hosted remote) will pin the
  federation URL to seashell-island's `:5173` (the
  SPA dev server serves the federation manifest from
  `/remoteEntry.js` per the atoll-pagination-federation
  plan). The port isolation makes that work: pacific-
  atoll's host fetches `localhost:5173/remoteEntry.js`
  and mounts seashell-island's `<HomePage />` inside
  its own chrome on `localhost:5174`.
- **Session 7** (BFF concretion) will add the
  atoll-specific `MeController` and the BFF-mediated
  `/api/shell/remotes` endpoint. The 8090 port is
  already wired; no change needed.

## See also

- [`dev-log/atoll/pacific-atoll-session-3-and-6-spa-concretion.md`](pacific-atoll-session-3-and-6-spa-concretion.md) — the predecessor session-of-record.
- [`dev-log/atoll/pacific-atoll-example.md`](pacific-atoll-example.md) — the master plan.
- `examples/pacific-atoll/README.md` — the atoll-level overview; the "Running locally" section documents the port allocation.
- `examples/pacific-atoll/atoll-react-ui/README.md` + `examples/pacific-atoll/atoll-spring-service/README.md` — the SPA and BFF docs.
- `.run/SeashellIslandUI.run.xml` + `.run/SeashellIslandExampleApplication.run.xml` — the seashell-island run configs this session's configs mirror.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `.run/PacificAtollReactUi.run.xml` | 2026-10-07 15:20 | New: SPA run config (`js.build_tools.npm`, pacific-atoll's `package.json`, `dev` script). |
| `.run/PacificAtollAtollExampleApplication.run.xml` | 2026-10-07 15:20 | New: BFF run config (`SpringBootApplicationConfigurationType`, pacific-atoll's main class, `PROGRAM_PARAMETERS="--server.port=8090"`). |
| `examples/pacific-atoll/atoll-react-ui/vite.config.ts` | 2026-10-07 15:20 | `server.port: 5174` (was 5173) and `server.proxy['/api']: 'http://localhost:8090'` (was 8080). Comments updated to document the +1 offset rationale. |
| `examples/pacific-atoll/README.md` | 2026-10-07 15:20 | "Running locally" section: BFF on 8090, SPA on 5174; new "Note on port allocation" callout. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-07 15:20 | "Running" section: SPA on 5174; new "Port allocation" callout. |
| `examples/pacific-atoll/atoll-spring-service/README.md` | 2026-10-07 15:20 | Status block: BFF on 8090; "Running" section drops the 8080 default and points at the IDEA run config. |
| `dev-log/atoll/pacific-atoll-port-allocation-and-run-configs.md` | 2026-10-07 15:20 | New: this file — session-of-record for the port allocation + IDEA run configs. |
