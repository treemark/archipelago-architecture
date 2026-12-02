# Step 6 — Dev hostname via nginx + mkcert — replaces loopback-only OAuth origins

## Summary

Step 5's Path A binding verified the wiring chain
end-to-end (`vite.config.ts` `127.0.0.1:5174` →
`GoogleAuthProvider` → GIS `gsi/button`), but the
console's GSI_LOGGER `The given origin is not allowed for
the given client ID` 403 confirmed that loopback
(`127.0.0.1`, `localhost`) origins are not aligned with
Google's modern Auth Platform's OAuth consent-screen
"Authorized domains" allow-list (plain hostnames only;
IP+port rejected on the `/auth/branding` page). The
modern Auth Platform wires the OAuth client "Authorized
JavaScript origins" together with the consent-screen
"Authorized domains" via a one-way sync that strips the
port and treats IP-only hosts as invalid. Net effect: a
loopback dev origin can't pass the second-stage domain
check on Google's edge.

The canonical dev escape adopted here is a real
loopback-resolving subdomain fronted by TLS-terminating
nginx in front of the existing Vite + Spring Boot dev
servers. mkcert provides locally-trusted dev certs so
Chrome doesn't warn; Google accepts HTTPS-only JS
origins on real domains as the standard.

### Architectural changes (Step 6-B: path-based dispatch adopted)

After the first nginx-cut, the user redirected to
"single apex + `/seashell/` path" instead of two hosts.
Step 6-B is that pivot. Updated:

1. New sibling module
   `examples/pacific-atoll/dev-proxy/` (`nginx.conf`,
   `mkcert.sh`, `README.md`, `.gitignore`). The module
   owns only the dev OS-level bridging: ports, cert, hosts.
   No `framework/` or `core/` deps.
2. **One** virtual server in `nginx.conf`, with
   path-based dispatch:
   - `dev.archipelago-architecture.com:8443/` →
     atoll Vite (`:5174`);
   - `…/api/*` → atoll BFF Spring (`:8090`);
   - `…/seashell/*` → seashell-island Vite (`:5173`,
     prefix preserved in `proxy_pass` to match seashell's
     `vite.config.ts` `base: '/seashell/'`);
   - `…/seashell/api/*` → seashell BFF Spring (`:8080`,
     reserved for Session G+ when seashell lands its own
     auth-aware surfaces).
   nginx longest-prefix-wins means `/seashell/api/...`
   matches before `/seashell/...` (and before `/api/...`),
   so the four routes don't trample each other.
3. `application.yml`'s `atoll.islands[0].baseUrl` updates
   from `http://localhost:5173/` to
   `https://dev.archipelago-architecture.com:8443/seashell/`
   so the atoll-side `<IslandMount>` iframe src and the
   `<BearerForwarder>.allowedOrigins` (auto-derived from
   `useIslands()`'s `/api/atoll/remotes` manifest, per
   Sessions E+F Phase 2) both align with the new same-origin
   external name. **The iframe is same-origin with the
   parent SPA** — `<BearerForwarder>`'s string-equality
   origin check covers it without changes.
4. **Seashell's `vite.config.ts` gains `base: '/seashell/'`**
   (`examples/seashell-island/react-ui/vite.config.ts`).
   Without `base`, Vite emits `/src/main.tsx`,
   `/@vite/client`, etc. — absolute paths that the iframe
   (now at `/seashell/`) would resolve through nginx to the
   **atoll** Vite upstream. With `base: '/seashell/'`, Vite
   emits `/seashell/src/main.tsx` / `/seashell/@vite/client`
   and nginx routes them to the seashell Vite upstream.
   This is the **only** consumer-library change in Step 6-B.
   Standalone access (`http://localhost:5173/seashell/`)
   reflects the same prefix; no regression.
5. The OAuth client's GCP Authorized JavaScript origins
   gains `https://dev.archipelago-architecture.com:8443`;
   loopback entries stay as fallback for non-nginx dev
   runs. **No seashell-only OAuth origin is needed** —
   same-origin `/seashell/...` inherits the atoll's.
   (GCP-side edit; outside repo.)
6. mkcert SAN list:
   `dev.archipelago-architecture.com` +
   `localhost` + `127.0.0.1` — one cert, three SANs.
   (Down from the original four when seashell had its own
   subdomain.)
7. Atoll + atoll-BFF `vite.config.ts` and the auth libs
   are **unchanged**. Vite keeps advertising loopback
   upstream; nginx is the only thing the browser sees on
   the public origin. The BFF's
   `archipelago.security.google.client-id` is unchanged.

### Constraints honored

- **No `core/` changes** — nginx is an `examples/`-level
  dev-ops concern; consumer-isolation principle preserved
  (per `documentation/architecture/fundamentals.md`
  §"Consumer-isolation principle").
- **Single SDK chokepoint** — no new `@react-oauth/google`
  imports; the auth flow runs unchanged through the
  Step 5 framework binding.
- **HTTPS-for-non-loopback** — Google OAuth refuses plain
  HTTP origins on real domains as of 2024+; mkcert
  bypasses the Chrome cert-warning UX without weakening
  the constraint.
- **Per-developer `/etc/hosts`** — never committed; only
  documented in `dev-proxy/README.md`.
- **Cert paths are per-machine** — `paths.local` is
  gitignored; nginx includes it at the top of the config.

### READMEs scanned

- `/` — `AGENTS.md`, `README.md` (Steps 1–5 prior reads).
- `examples/pacific-atoll/` — `README.md` (this turn).
- `examples/pacific-atoll/atoll-react-ui/` — `README.md`
  (this turn).
- `examples/pacific-atoll/atoll-spring-service/` —
  `application.yml` (this turn; the local README was
  read in Session D and is unchanged for Step 6).
- `core/react/authentication/google/` — `README.md`
  (Step 5 read; no re-read needed for Step 6).
- `dev-log/` — `README.md` (Step 5 read).
- `dev-log/authentication/` — `README.md` (Step 5 read
  + this turn for chronology append).
- `dev-log/authentication/atoll-integration-step5-google-login-component-binding.md`
  (Step 5 read; this turn appends a Change-log row).
- `documentation/architecture/` — `fundamentals.md`
  §"Framework values" + §"Glossary" (Steps 1–5 reads).
- `examples/pacific-atoll/dev-proxy/` — `README.md`,
  `nginx.conf`, `mkcert.sh`, `.gitignore` (this session's
  new module).
- `examples/seashell-island/react-ui/vite.config.ts`
  (Step 6-B new scope — read this turn; needed the `base:`
  field for path-based iframe mount).
- `examples/seashell-island/README.md` (line 282-286:
  hash-routed + iframe sandbox confirmation; read this
  turn).

## Recommended next steps

- Per-machine (one-time):
  `brew install mkcert && mkcert -install`. Then
  `./examples/pacific-atoll/dev-proxy/mkcert.sh`
  (writes `paths.local`). Then append the
  `/etc/hosts` line (documented in
  `dev-proxy/README.md` — never committed).
- Per-session: `nginx -t -c $(pwd)/examples/pacific-atoll/
  dev-proxy/nginx.conf` then `nginx -c …` to start.
  Existing `pnpmDev` / `bootRun` start on their
  unchanged ports (`:5174`/`:8090`; seashell `:5173`/`:8080`).
- GCP side (one-time): add
  `https://dev.archipelago-architecture.com:8443` to
  OAuth client Authorized JavaScript origins.
- Re-run §"Sign-in happy path" verbatim from
  `google-oauth-test-plan.md`, but at the new URL. The
  GIS button now posts a real-domain `Origin` header;
  Google matches against the new JS origin; the popup
  opens; the framework's `<MePanel>` appears with the
  email.
- Future: when seashell-island lands its own auth
  integration (Session G+), no GCP JS-origin add is
  required — same-origin `/seashell/` inherits the
  atoll's `https://dev.archipelago-architecture.com:8443`.

### Step 6-C (regression fix): Vite host-allow-list

Step 6 made the dev URL a real subdomain, but the
plan stopped at the nginx + mkcert surface. Live
verification on `https://dev.archipelago-architecture.com:8443/`
hits Vite's "Blocked request. This host
('dev.archipelago-architecture.com') is not allowed."
page: once `server.host` is set to a literal value
(`'127.0.0.1'` in both Vite configs), Vite engages
its host-allow-list and only loopback names are
permitted. nginx faithfully forwards the real-subdomain
`Host` header, so Vite rejects it. Same shape for any
onward `/seashell/...` request that the iframe /
direct browser access sends to the seashell-upstream
`:5173` Vite. Fix: literal
`server.allowedHosts: ['dev.archipelago-architecture.com']`
in both `vite.config.ts` files (matches the single
`server_name` in `examples/pacific-atoll/dev-proxy/nginx.conf`;
dns-style LAN auto-allow remains, loopback access is
unchanged because Vite always allows `localhost` +
`127.0.0.1`). The Vite template in
`build-plugin/src/main/groovy/.../ScaffoldIslandPlugin.groovy`
does not emit `allowedHosts`, so new islands would
have to opt-in if they adopt the same nginx-fronted
dev URL — left as scaffold follow-up since the sample
island today runs standalone.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `examples/pacific-atoll/dev-proxy/nginx.conf` | 2026-11-04 13:30 (13:55 Step 6-B) | New: TLS reverse proxy, single server `dev.archipelago-architecture.com:8443` with `events {}` + `http { include paths.local; server { … } }`. Path-based dispatch: `/` → atoll Vite `:5174`; `/api/` → atoll BFF `:8090`; `/seashell/` → seashell Vite `:5173` (prefix preserved in `proxy_pass`); `/seashell/api/` → seashell BFF `:8080` (reserved for Session G+). |
| `examples/pacific-atoll/dev-proxy/mkcert.sh` | 2026-11-04 13:30 (13:55 Step 6-B) | New: helper. Runs `mkcert -cert-file … -key-file …` for three SANs (`dev.archipelago-architecture.com`, `localhost`, `127.0.0.1`) and writes the resolved paths to `paths.local` for nginx to include. (Step 6-B: dropped the seashell SAN; cert is for the single apex.) |
| `examples/pacific-atoll/dev-proxy/README.md` | 2026-11-04 13:30 (13:55 Step 6-B) | New: bring-up recipe — mkcert install, `mkcert.sh` run, **single** `/etc/hosts` line (Step 6-B update from two-line snippet), `nginx -t` then `nginx -c …`, GCP-origin-add steps, note that seashell OAuth inherits via same-origin. URLs table shows the four path-based routes. |
| `examples/pacific-atoll/dev-proxy/.gitignore` | 2026-11-04 13:30 | New: ignores `cert.pem`, `cert-key.pem`, `paths.local` (per-machine artifacts). |
| `examples/seashell-island/react-ui/vite.config.ts` | 2026-11-04 13:55 (Step 6-B, NEW SCOPE) | Add: `base: '/seashell/'` constant. Required because the iframe (now same-origin `/seashell/`) issues asset requests like `/seashell/src/main.tsx` and `/seashell/@vite/client`, which nginx routes back to this Vite via prefix-preserving `proxy_pass`. Without `base`, Vite would emit absolute `/` paths that hit the atoll upstream. Standalone `http://localhost:5173/seashell/` reflects the prefix. |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-11-04 13:30 (13:55 Step 6-B) | Update: `atoll.islands[0].baseUrl` from `http://localhost:5173/` to **`https://dev.archipelago-architecture.com:8443/seashell/`** (Step 6-B update from `https://dev.seashell.archipelago-architecture.com:8443/`) so `<IslandMount>` iframe src + `<BearerForwarder>` allowedOrigins both align with the new same-origin external name. Inline comment explains the nginx+mkcert+seashell-vite-base coupling. |
| `dev-log/authentication/google-oauth-test-plan.md` | 2026-11-04 13:30 | Update: §"Pre-flight: GCP OAuth client" gains the real-hostname bullet; §"Common failure modes (ranked)" gains the real-hostname 403 row. |
| `dev-log/authentication/atoll-integration-step5-google-login-component-binding.md` | 2026-11-04 13:30 | Append: one Change-log row recording the move from loopback-only to real-subdomain sign-in via Step 6. |
| `dev-log/authentication/README.md` | 2026-11-04 13:30 | Append: chronology bullet for Step 6. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-11-04 13:30 | Append: §"Running with a real hostname (Step 6)" pointer to `../dev-proxy/README.md`. |
| `examples/pacific-atoll/README.md` | 2026-11-04 13:30 | Append: §"Dev hostname via nginx" pointer to `dev-proxy/README.md`. |
| `examples/pacific-atoll/atoll-react-ui/vite.config.ts` | 2026-11-04 18:25 (Step 6-C) | Add `server.allowedHosts: ['dev.archipelago-architecture.com']`. Required because Vite's host-allow-list (engaged once `server.host: '127.0.0.1'` is set) only allows loopback names by default; nginx forwards the real subdomain in the `Host` header. New `Key choices:` bullet in the header JSDoc references this log. |
| `examples/seashell-island/react-ui/vite.config.ts` | 2026-11-04 18:25 (Step 6-C) | Add `server.allowedHosts: ['dev.archipelago-architecture.com']`. Same rationale; seashell's `:5173` upstream also sees the real-subdomain `Host` header for every `/seashell/...` request. New `Key choices:` bullet in the Step-6 comment block. |
| `dev-log/authentication/google-oauth-test-plan.md` | 2026-11-04 18:25 (Step 6-C) | Append one row to "Common failure modes (ranked)" for the Vite host-block symptom (cause + fix). |
| `dev-log/authentication/atoll-integration-step6-dev-hostname-via-nginx-and-hosts-file.md` | 2026-11-04 18:25 (Step 6-C) | Append this entry: Step 6-C subsection + change-log rows. Continues the same logical task per AGENTS.md §5. |
| `dev-log/authentication/README.md` | 2026-11-04 18:25 (Step 6-C) | Append: chronology bullet for Step 6-C. |
