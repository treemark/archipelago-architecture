# examples/pacific-atoll/dev-proxy

TLS reverse proxy for the pacific-atoll + seashell-island
dev servers. Owned by
[`dev-log/authentication/atoll-integration-step6-dev-hostname-via-nginx-and-hosts-file.md`](../../../dev-log/authentication/atoll-integration-step6-dev-hostname-via-nginx-and-hosts-file.md).

## Why this exists

Google's modern Auth Platform wires the OAuth client
"Authorized JavaScript origins" together with the
consent-screen "Authorized domains" via
`console.cloud.google.com/auth/clients/…`. The
`/auth/branding` page only accepts bare hostnames (no IP,
no port) — dev-loopback origins (`http://127.0.0.1:5174`)
fail the domain-sync step. The standard dev escape is a
real loopback-resolving subdomain + HTTPS; mkcert
delivers locally-trusted certs that Chrome doesn't reject,
and Google's edge accepts HTTPS origins on real domains.

## One-time setup

1. Install mkcert:

    ```bash
    brew install mkcert
    mkcert -install          # installs the local CA on this machine
    ```

2. Generate the dev cert + write `paths.local`:

    ```bash
    cd examples/pacific-atoll/dev-proxy
    ./mkcert.sh
    ```

    `paths.local` is gitignored.

3. Add the loopback-resolving hostname to `/etc/hosts`
   (per-machine; **never commit**):

    ```
    127.0.0.1   dev.archipelago-architecture.com
    ```

   Single host; seashell-island rides the same apex at the
   `/seashell/` path (port-based nginx rewrites are not
   needed; see the `application.yml` `atoll.islands[0].baseUrl`
   comment for the routing handoff).

## Per-session bring-up

nginx serves both SPAs as **static Vite bundles** (`dist-spa/`) —
no Vite dev server — and proxies the two BFFs, mirroring the cloud
shape. Start the BFFs on their unchanged ports (atoll `:8090`,
seashell `:8080`), then:

```bash
# Builds both SPAs (assemble → pnpm run build → vite build), builds
# the image, and starts the container.
./gradlew :examples:pacific-atoll:dev-proxy:runDevProxy
./gradlew :examples:pacific-atoll:dev-proxy:stopDevProxy
```

The `dist-spa/` dirs are bind-mounted read-only; after an SPA change
run `./gradlew :examples:pacific-atoll:atoll-react-ui:assemble` (or
the seashell equivalent) — no nginx restart needed.

## URLs after nginx is up

| URL | Origin | Upstream |
|---|---|---|
| `https://dev.archipelago-architecture.com:8443/` | Pacific-atoll SPA | static `atoll-react-ui/dist-spa` (SPA fallback to `index.html`) |
| `https://dev.archipelago-architecture.com:8443/api/*` | Pacific-atoll BFF | `localhost:8090` (Spring) |
| `https://dev.archipelago-architecture.com:8443/seashell/*` | Seashell SPA (same-origin iframe mount) | static `seashell-island/react-ui/dist-spa` (`base: '/seashell/'`) |
| `https://dev.archipelago-architecture.com:8443/seashell/api/*` | Seashell BFF (no rewrite; BFF `server.servlet.context-path: /seashell`) | `localhost:8080` (Spring) |

The atoll SPA's `<IslandMount>` iframe src is now
`https://dev.archipelago-architecture.com:8443/seashell/`
(driven by `application.yml`'s `atoll.islands[0].baseUrl`).
The iframe is **same-origin** with the parent SPA; the
existing `<BearerForwarder>.allowedOrigins` (auto-derived
from `/api/atoll/remotes`) covers it.

## Required GCP-side edit

Add to OAuth client
`409252767812-c7vo1q1c1j241hr02j6igudks9b12bbv.apps.googleusercontent.com`
> Authorized JavaScript origins:

- `https://dev.archipelago-architecture.com:8443`

Keep the loopback entries (`http://127.0.0.1:5174`,
`http://localhost:5174`) as fallback for non-nginx dev
runs.

When seashell-island eventually lands its own
GIS-button integration (Session 7+), no new OAuth origin
is needed — same-origin `/seashell/` inherits the atoll's.

## Cleanup

```bash
./gradlew :examples:pacific-atoll:dev-proxy:stopDevProxy
mkcert -uninstall
rm -f cert.pem cert-key.pem paths.local
```
