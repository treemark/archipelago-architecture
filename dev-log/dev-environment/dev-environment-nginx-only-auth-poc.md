# Dev environment — nginx-only authentication proof-of-concept (session 1, plan)

## Summary

Session 1 of the `dev-environment` folder. Goal: bring the
authentication proof-of-concept up with the
`examples/pacific-atoll/dev-proxy` nginx as the **only** front
door — a single TLS origin that maps both front ends (the atoll
master SPA, the seashell-island SPA) and forwards to the two BFFs
(the atoll BFF, the seashell-island BFF).

This session is **plan-only**. No code changes. The session's
job was to establish what the bring-up actually requires, to
surface the constraints that the previous sessions left implicit,
and to lay out the phased plan with explicit verification gates.

### The shape being targeted

```
                       https://dev.archipelago-architecture.com:8443
                                      │
                          ┌───────────┴───────────┐
                          │   dev-proxy (nginx)   │
                          │   TLS termination      │
                          │   + path dispatch      │
                          └───┬───────────┬────────┘
                              │           │
        ┌─────────────────────┴──┐     ┌──┴─────────────────────┐
        │  front end (atoll SPA) │     │  front end (island SPA)│
        │  served or proxied     │     │  served or proxied     │
        └─────────────────────┬──┘     └──┬─────────────────────┘
                             │             │
                    ┌────────┴──┐    ┌─────┴────────┐
                    │ atoll BFF │    │ island BFF   │
                    │  :8090    │    │  :8080       │
                    └───────────┘    └──────────────┘
```

Both BFFs stay as separate processes with separate ports. The
nginx layer is the only thing the browser talks to, and it is
same-origin for both front ends — which is what makes the
Bearer-across-iframe protocol work without a cross-origin hop
(see `documentation/architecture/auth-bearer-across-iframe.md`).

### What already exists

The dev-proxy module is landed and containerized:

- `examples/pacific-atoll/dev-proxy/nginx.conf` — the routing.
- `examples/pacific-atoll/dev-proxy/Dockerfile` — nginx-only
  image (`FROM nginx:1.27.5-alpine`).
- `examples/pacific-atoll/dev-proxy/docker-compose.yaml` — single
  service, loopback-only port map `127.0.0.1:8443:8443`,
  `host.docker.internal:host-gateway` for upstream reach.
- `examples/pacific-atoll/dev-proxy/build.gradle` — the
  `archipelago.docker-image` plugin plus `runDevProxy` /
  `stopDevProxy` tasks.
- `examples/pacific-atoll/dev-proxy/mkcert.sh` — local cert
  generation.

The current routing is four `proxy_pass` blocks with
longest-prefix-wins dispatch:

| Path | Upstream | Consumer |
|---|---|---|
| `/` | `:5174` | atoll SPA (Vite dev server) |
| `/api/` | `:8090` | atoll BFF |
| `/seashell/` | `:5173` | seashell SPA (Vite dev server) |
| `/seashell/api/` | `:8080` → rewritten to `/api/` | seashell BFF |

The `/seashell/api/` rewrite is the Act H.7 fix from
`dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md`
— with a URI in `proxy_pass`, nginx replaces the matched prefix;
without one, it forwards the original URI and the BFF 404s.

### The decision this session has to make

**Should nginx serve the front ends as static files, or proxy
them to Vite?**

This is the question that determines the whole shape of the
work, and it was left open by the earlier sessions. The
`nginx.conf` as committed is a **pure reverse proxy** — there is
no `root`, `try_files`, or `alias` directive anywhere in it.
The two candidate shapes:

| | A — proxied to Vite (today) | B — static `dist/` behind nginx |
|---|---|---|
| Processes | 2 Vite + 2 Spring + nginx | 2 Spring + nginx (after a build) |
| Rebuild loop | HMR, instant | re-run `vite build` |
| `base: '/seashell/'` | Required | Not required |
| `server.allowedHosts` | Required on both Vites | Not required |
| `link:` resolution risk | Contained (dev only) | **Real** — see constraint 3 |
| `BrowserRouter` + path prefix | Works (dev server) | Needs a SPA-fallback rewrite |

The user's framing in this session was *"focus on bringing up the
authentication proof of concept with just the
`examples/pacific-atoll/dev-proxy` nginx"*, which reads as shape
B — nginx as the only front door, with the SPAs as artifacts it
serves rather than processes it forwards to. That reading is
recorded here as the **working hypothesis**, but it is not yet a
locked decision, because constraint 3 below (the `link:`
resolution) is a real risk that shape B exposes and shape A does
not.

### The four constraints that shape the work

These were discovered by reading the source during this session.
Three of them contradict documentation that is currently in the
repo, so they are recorded here with their evidence.

#### Constraint 1 — the `pnpmDev` Gradle task does not exist

`./gradlew :examples:pacific-atoll:atoll-react-ui:tasks --all`
lists **no** `dev` or `pnpmDev` task. The available tasks are
`assemble`, `buildImage`, `buildReact`, `clean`,
`cleanViteDepsCache`, `pnpmBuild`, `pnpmInstall`, `pnpmSetup`,
`pnpmTest`, `test`. There are zero `npm_run` / `pnpm_run` tasks
registered anywhere in `build-plugin/src/main/`.

The task was removed in commit `b6329cb` ("refactor work on
seashell island typescript generation/pagiation", 2026-10-07),
which deleted the `tasks.register('pnpmDev')` block and its
alias from `examples/seashell-island/react-ui/build.gradle`.

**Nine documentation files still instruct the reader to run it**,
including three that this bring-up would otherwise follow
verbatim:

- `dev-log/authentication/google-oauth-test-plan.md` §Step 3.
- `examples/pacific-atoll/README.md` §"Running locally".
- `examples/pacific-atoll/atoll-react-ui/README.md` §"Running".
- `examples/seashell-island/react-ui/README.md` §"Running".
- Plus four `dev-log/` entries that describe the old flow.

**Working paths that do exist** (both confirmed):

- The IDEA run configurations `.run/PacificAtollReactUi.run.xml`
  and `.run/SeashellIslandUI.run.xml` — both are
  `js.build_tools.npm` configurations running the `dev` script.
  This is the "click Run" path the `examples/pacific-atoll/README.md`
  §"Note on port allocation" already describes for the BFFs.
- `pnpm run dev` invoked directly in the SPA directory.

Consequence for this session: the bring-up runbook must use one
of those two paths, and the nine stale references are a separate
documentation-cleanup item (they are *not* auth-specific and
arguably belong in `dev-log/misc/`).

#### Constraint 2 — `dist/` is `tsc` output, not Vite output

`examples/pacific-atoll/atoll-react-ui/package.json` declares two
separate build scripts:

```json
"build":      "tsc",          // ← what Gradle's pnpmBuild runs
"build-vite": "vite build",
```

`ReactContainerPlugin.pnpmBuild` executes `pnpm run build` — so
the Gradle `assemble` task produces **`tsc` output**: `.js` +
`.d.ts` files in `dist/`, with **no `index.html` and no
`assets/` directory**. Verified on disk: `atoll-react-ui/dist/`
contains `main.js`, `main.d.ts`, `shell/`, `test/` — and
`dist/index.html` and `dist/assets/` do not exist.

`examples/seashell-island/react-ui/dist/` *does* contain
`index.html` and `assets/`, but it is **stale** — it holds
`@mf-types/`, `remoteEntry.js`, and eight `__virtual_mf_*`
assets from the removed federation runtime (Session L). It is a
leftover from before the iframe-mount swap, not a current build.

The `buildImage` task is an explicit stub:

> `Build container image (DOCKERFILE WIRING PENDING — see
> open-questions file)`

Consequence: shape B (static serving) needs a **new build path**
that actually emits a Vite bundle into a directory nginx can
serve. `pnpm run build-vite` does that, but it is not wired to
any Gradle task, and its output directory defaults to `dist/` —
the same directory `tsc` writes to. That collision needs
resolving (separate `outDir`, or a distinct build dir).

#### Constraint 3 — the `link:` dependencies resolve to TypeScript source

Every `core/react/*` library declares:

```json
"main":   "./src/index.ts",
"types":  "./src/index.ts",
```

So the SPA's
`node_modules/archipelago-architecture-core-react-authentication`
symlinks to `core/react/authentication` — **source, not `dist/`** —
even though `core/react/authentication/dist/` exists with
compiled `.js` + `.d.ts` (produced by `buildReactLib`).

The `link:` isolation creates a second problem. The auth library's
own React resolves to a **different pnpm store path** than the
SPA's:

```
SPA:   examples/pacific-atoll/atoll-react-ui/node_modules/.pnpm/react@18.3.1/node_modules/react
Lib:   core/react/authentication/node_modules/.pnpm/react@18.3.1/node_modules/react
```

Same version, different physical copies. This is precisely the
dual-React-copy hazard that forced
`resolve.dedupe: ['react', 'react-dom']` into every `vitest.config.ts`
in the repo — the atoll SPA's config comment says it is
*"REQUIRED per atoll's documented pre-flight — without dedupe the
framework auth hooks' `useState` resolves to `null`"*.

In dev, Vite's pre-bundle plus the dedupe directive papers over
this. In a **production bundle**, the same hazard applies, and
shape B is the shape that surfaces it.

Consequence: shape B likely needs the auth libraries to expose a
compiled entry (`main` → `dist/index.js`), or the SPAs to
`resolve.dedupe` the same way in `vite.config.ts` (not just
`vitest.config.ts`). This is the single largest risk in the
nginx-only plan and it needs an explicit answer before the
build wiring is written.

#### Constraint 4 — `nginx.conf` is reverse-proxy-only

Confirmed by grep: no `root`, `try_files`, or `alias` directive
exists in the committed `nginx.conf`. The `Dockerfile` copies
only `nginx.conf` and `paths-docker.local` — no static assets.

Consequence: switching to shape B is an `nginx.conf` change
(add `root` + `try_files` per front end), a `Dockerfile` change
(copy the built assets in), and a `docker-compose.yaml` change
(bind-mount or bake the asset directories).

### What the bring-up must prove

The authentication proof-of-concept is the point of the exercise.
The end state to demonstrate:

1. `https://dev.archipelago-architecture.com:8443/` serves the
   atoll chrome (sign-in button present, island menu rendered).
2. Clicking "Sign in with Google" opens the GIS popup and
   completes — i.e. the OAuth JS origin
   `https://dev.archipelago-architecture.com:8443` is accepted by
   Google's consent-screen domain sync.
3. `<MePanel>` renders the signed-in email.
4. `GET /api/auth/me` returns 200 with the `MeResponse` shape.
5. Navigating to the seashell island mounts the iframe; the
   atoll's `<BearerForwarder>` posts the Bearer; the island's
   `<BearerMessageReceiver>` writes it through to the Bearer
   cache; the island's SDK injects `Authorization: Bearer …`.
6. `GET /seashell/api/hello` returns 200 with `HelloResponse`.

Items 4–6 are the **cross-iframe round-trip** that
`dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md`
left open. That log's last recorded state (Act H.7, 2026-11-06)
is: the `/error` permit landed, the nginx URI-rewrite landed, and
the **live walkthrough re-run was still outstanding**.

### Phased bring-up plan

Each phase has a verification gate. Do not proceed past a failed
gate — each phase's failure mode is distinct and the diagnosis
differs.

| Phase | Work | Gate |
|---|---|---|
| 0 | Baseline inventory. Record what is running, on which ports, and which origin. Confirm the two BFFs boot and answer `/api/auth/me` with the framework's 401 envelope (no Bearer). | `curl` the two BFFs directly on `:8090` / `:8080`. |
| 1 | Bring up the existing shape A (nginx proxying to Vite) to confirm the **baseline works at all** — isolating "is the auth path broken?" from "is my new build broken?". | `https://dev.archipelago-architecture.com:8443/` returns the atoll chrome; `/api/atoll/remotes` returns the manifest. |
| 2 | Decide the front-end serving shape. Answer constraint 3 (the `link:` / compiled-entry question) before writing build wiring. | A written decision in this folder. |
| 3 | Build wiring for shape B (if chosen). Produce a Vite bundle per SPA into a directory nginx can serve; resolve the `tsc`/`vite` `outDir` collision from constraint 2. | The build emits `index.html` + `assets/` per SPA. |
| 4 | nginx changes for shape B: `root` + `try_files` per front end; Dockerfile copies the assets; compose binds them. Keep the `/seashell/api/` URI-rewrite exactly as Act H.7 left it. | `nginx -t` clean; the container serves both front ends. |
| 5 | Full walkthrough, items 1–6 above. | All six green. |
| 6 | Close-out: document the operator runbook; fix the stale `pnpmDev` references; note the auth walkthrough's remaining items. | — |

Phase 1 is deliberately placed **before** any build work. The
authentication walkthrough has been broken across many sessions;
changing the front-end serving model and the auth path in the
same step would make the two indistinguishable when something
breaks.

### Known items this work does not own

Surfaced during the read; they are adjacent, not in scope here.

- `dev-log/authentication/README.md` has **zero mentions of Acts
  H.1–H.7** — the entire JDK-only-verifier rewrite, the `/error`
  permit, and the nginx URI-rewrite are absent from the folder's
  chronology.
- `dev-log/authentication/google-oauth-test-plan.md` §Pre-flight
  still claims *"There is no JWKS cache (Session H's TODO)"* —
  but Act H.4 added a 5-minute JWKS cache
  (`GoogleAuthenticationProvider.JWKS_CACHE_TTL`).
- `PacificAtollSecurityIT.anonymousAtollRemotesReturnsManifest`
  asserts `baseUrl == "http://localhost:5173/"` while
  `application.yml` was re-pinned to
  `https://dev.archipelago-architecture.com:8443/seashell/` in
  Step 6. That assert was never synced — this is the 7/8 IT
  failure, and it is config drift, not an auth defect.
- `dev-log/authentication/jwks-and-offline-laptops.md` (Session H)
  was never written.
- `examples/pacific-atoll/dev-proxy/README.md` §"Per-session
  bring-up" documents only the bare-nginx flow, while the
  canonical bring-up is now
  `./gradlew :examples:pacific-atoll:dev-proxy:runDevProxy`.
- `core/react/authentication/README.md` says "12 receiver cases";
  the test file has 11.

### Session 2 (act) — static serving implemented

Shape B adopted: nginx serves both SPAs' `dist-spa/` bundles and proxies
the BFFs. Build contract follows the Gradle convention: `assemble` →
`buildReact` → `pnpmBuild` → `pnpm run build` (ReactContainerPlugin,
unchanged). Each SPA's `build` is now `tsc --noEmit && vite build`
(`build-vite` removed), `outDir: 'dist-spa'` (no `tsc` collision).
nginx.conf: `root`+`try_files` SPA fallback, hashed-asset caching,
`/seashell` root dir + 301, BFF proxies kept (H.7 rewrite intact).
compose bind-mounts both bundles read-only; `runDevProxy` now
`dependsOn` both SPAs' `assemble`.

Verified: both assembles succeed; one React copy per bundle (constraint
3: no dedupe needed so far); seashell assets carry `/seashell/`;
`runDevProxy` recreates the container, `nginx -t` ok; curl: `/`, deep
routes, `/seashell/` 200; missing assets 404; `/seashell` 301; JS
content-type ok. `/api/auth/me` and `/seashell/api/hello` return 502
because the BFFs were not running (expected).

Not yet done: P4 browser walkthrough (BFFs up, Google sign-in, Bearer
round-trip); runtime check for dual-React `useState` null.

### Session 2 addendum — production URL mapping (no proxy remap)

Finding: opening `/seashell/` directly made `isStandalone()` true → SDK
`baseUrl ''` → `/api/hello` → nginx routed to the atoll BFF → 404 (the
`''` branch relied on Vite's dev proxy). Also `main.tsx` fetched
`/api/auth/google/config` from the atoll BFF by accident.

Decision (Option 1): BFFs own their production paths. Seashell BFF
`server.servlet.context-path: /seashell` (controllers stay `/api/**`);
atoll BFF stays `/`. nginx forwards `/seashell/api/` with no rewrite (H.7
rewrite removed). SPA `API_BASE` = Vite `BASE_URL` minus slash, used by
`client.ts` and `main.tsx`; Vite dev proxy now `/seashell/api` (no rewrite).

Verified: seashell SPA vitest 20/20; seashell BFF tests 18/0 failures;
SPA assemble ok; `runDevProxy` ok. Pending: restart seashell BFF (old
process has context-path `/`), then re-check `/seashell/api/hello` and the
P4 walkthrough. OpenAPI paths stay `/api/...` (springdoc ignores the
context path).

### Current state (end of session 2)

Working (user-verified in browser):

- Direct `https://dev.archipelago-architecture.com:8443/seashell/`:
  Google sign-in works and the Hello button returns authenticated
  data via `/seashell/api/hello` (seashell BFF, context-path
  `/seashell`).
- nginx serves both `dist-spa` bundles; BFFs proxied unrewritten.

**Open bug:** from the atoll at
`https://dev.archipelago-architecture.com:8443/`, clicking the
**Seashell** menu item renders a **blank page** (iframe-mount path).
Not yet diagnosed. Hypotheses, in order:

1. Atoll route `<AtollIslandsRouter>` path `/seashell` vs nginx
   `location = /seashell` (301 to `/seashell/`) and the `try_files`
   SPA fallback; the iframe `src` (`atoll.islands[0].baseUrl`) may
   not load, or a reload of `/seashell` lands on the island SPA.
2. Frame-blocking headers (Spring Security default
   `X-Frame-Options: DENY` / CSP `frame-ancestors`, or nginx). Check
   the console and `curl -I` on `/seashell/`.
3. `<IslandMount>` sandbox allow-list missing a needed token.
4. Runtime error in the atoll production bundle (constraint 3, dual
   React: `useState` null). Check the console.
5. `/api/atoll/remotes` manifest content (`baseUrl` / `pathPrefix`).

### Session 3 — blank-iframe root cause + fix

Server side ruled out via curl: `/api/atoll/remotes`, `/seashell/`
(no frame headers; nginx serves it), and
`/seashell/api/auth/google/config` all 200. Browser console showed an
empty-message react-router invariant (`useRoutes` outside a Router) from
`<AtollIslandsRouter>`. Cause: duplicate `react-router-dom` copies (app
vs symlinked `core/react/atoll` `node_modules`), so the Router context
was invisible to the lib (constraint 3, dual-package). Fix:
`resolve.dedupe` for `react`, `react-dom`, `react-router-dom` in the
atoll `vite.config.ts` (listing `react-router` breaks the build:
unresolvable from react-router-dom's pnpm dir). Rebuilt: `createContext`
count 18 → 12. **Browser re-test pending** (reload, click Seashell).


### Recommended next steps

- **Re-test in browser** (session 3 dedupe fix): reload, click Seashell,
  expect the iframe to render. Consider moving react/react-router-dom to
  `peerDependencies` of `core/react/atoll` (structural fix).
- Then complete P4: Bearer round-trip atoll to iframe
  (`<BearerForwarder>` to `<BearerMessageReceiver>`); expect
  `/seashell/api/hello` 200 inside the iframe.
- Update seashell health checks / IDEA run config if they assume
  `:8080/actuator/health` (now `/seashell/actuator/health`).
- `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml`
  shows modified in git but was not edited in session 2 (user edit?).
- Optional: declare `dist-spa` as a `pnpmBuild` output in
  `ReactContainerPlugin` (framework change; belongs in `dev-log/core/`).
- Fix the nine stale `pnpmDev` doc references (separate small pass).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/dev-environment/README.md` | 2026-12-01 21:56 | New: folder README. Scope (operator's view of the reference deployment), in/out-of-scope table, chronology, conventions. |
| `dev-log/dev-environment/dev-environment-nginx-only-auth-poc.md` | 2026-12-01 21:58 | New: this file. Session 1 (plan-only) — the nginx-only auth PoC bring-up plan, the four constraints, the phased plan with gates, and the adjacent known items. |
| `dev-log/README.md` | 2026-12-01 21:58 | Updated: §Subfolders gains a `dev-environment/` entry. |
| `examples/pacific-atoll/atoll-react-ui/package.json` | 2026-12-01 22:55 | `build` → `tsc --noEmit && vite build`; removed `build-vite`. |
| `examples/seashell-island/react-ui/package.json` | 2026-12-01 22:55 | Same `build` change; removed `build-vite`. |
| `examples/pacific-atoll/atoll-react-ui/vite.config.ts` | 2026-12-01 22:55 | `build.outDir: 'dist-spa'`. |
| `examples/seashell-island/react-ui/vite.config.ts` | 2026-12-01 22:55 | `build.outDir: 'dist-spa'`. |
| `examples/pacific-atoll/atoll-react-ui/.gitignore` | 2026-12-01 22:55 | Ignore `dist-spa`. |
| `examples/seashell-island/react-ui/.gitignore` | 2026-12-01 22:55 | Ignore `dist-spa`. |
| `examples/pacific-atoll/dev-proxy/nginx.conf` | 2026-12-01 22:56 | Static serving + SPA fallback + caching; BFF proxies kept. |
| `examples/pacific-atoll/dev-proxy/docker-compose.yaml` | 2026-12-01 22:56 | Bind-mount both `dist-spa` dirs. |
| `examples/pacific-atoll/dev-proxy/build.gradle` | 2026-12-01 22:57 | `runDevProxy` dependsOn both SPA `assemble` tasks. |
| `examples/pacific-atoll/dev-proxy/README.md` | 2026-12-01 22:58 | New bring-up, URL table, cleanup. |
| `dev-log/dev-environment/dev-environment-nginx-only-auth-poc.md` | 2026-12-01 22:59 | Session 2 summary + change-log rows. |
| `examples/seashell-island/spring-service/src/main/resources/application.yml` | 2026-12-01 23:15 | `server.servlet.context-path: /seashell`. |
| `examples/pacific-atoll/dev-proxy/nginx.conf` | 2026-12-01 23:15 | `/seashell/api/` forwards unrewritten. |
| `examples/seashell-island/react-ui/src/api/apiBase.ts` | 2026-12-01 23:16 | New: `API_BASE` / `apiPath()` from Vite `BASE_URL`. |
| `examples/seashell-island/react-ui/src/api/apiBase.test.ts` | 2026-12-01 23:16 | New: 2 cases. |
| `examples/seashell-island/react-ui/src/api/client.ts` | 2026-12-01 23:16 | `baseUrl` = override ?? `API_BASE`; removed standalone branch. |
| `examples/seashell-island/react-ui/src/main.tsx` | 2026-12-01 23:16 | Google config path via `apiPath()`. |
| `examples/seashell-island/react-ui/vite.config.ts` | 2026-12-01 23:16 | Dev proxy `/seashell/api` (no rewrite). |
| `examples/seashell-island/react-ui/.env.development` | 2026-12-01 23:16 | Comment updated. |
| `examples/pacific-atoll/dev-proxy/README.md` | 2026-12-01 23:17 | URL table: no rewrite. |
| `dev-log/dev-environment/dev-environment-nginx-only-auth-poc.md` | 2026-12-01 23:20 | Current state, open blank-iframe bug + hypotheses, rewritten next steps. |
| `dev-log/dev-environment/README.md` | 2026-12-01 23:20 | Chronology: session 2 entry. |
| `examples/pacific-atoll/atoll-react-ui/vite.config.ts` | 2026-12-01 23:50 | `resolve.dedupe` (react, react-dom, react-router-dom) to fix blank iframe. |
| `dev-log/dev-environment/dev-environment-nginx-only-auth-poc.md` | 2026-12-01 23:52 | Session 3 summary. |
