# Pacific-atoll Google OAuth end-to-end validation — test plan

## Purpose

A reproducible runbook for validating the real Google
OAuth path on pacific-atoll (`examples/pacific-atoll/`)
on this branch. Covers:

- Pre-flight environment + GCP OAuth client setup.
- BFF + SPA bring-up to a working shell.
- A **blank-page diagnostic tree** (the most common
  first-time-setup failure: `127.0.0.1:5174/` resolves to
  the dev server but renders a white `<div id="root">`).
- Sign-in happy path + Bearer round-trip + negative tests.
- Troubleshooting + out-of-scope notes for Sessions G/H.

Branch state assumed: after
[`dev-log/authentication/atoll-integration-session-f-bearer-across-iframe-protocol.md`](atoll-integration-session-f-bearer-across-iframe-protocol.md)
(Phases 1, 2, 3 landed). The atoll shell signs in +
emits Bearer via the SPA chrome; the cross-iframe
delivery to an island SPA is **out of scope here** (Session
G). Tests in this document cover the atoll-shell-only
path, which is the largest useful end-to-end signal
available today.

## Pre-flight: environment

| Tool | Used for | Expected |
|------|----------|----------|
| JDK 21 | Gradle, BFF compile/run | Any 21 LTS |
| Gradle 8.14 | `./gradlew …` | Wrapper checked in |
| Node 22 / pnpm 9.5 | `archipelago.react-lib` provisions these via `com.github.node-gradle.node` | Auto-provisioned on first run; no manual install needed |
| `curl` | BFF smoke tests | macOS ships it |
| A Chromium-based browser | GIS popup | Chrome / Edge / Safari (Brave works) |

Verify:

```bash
./gradlew --version | head -3   # Gradle 8.14
./gradlew :examples:pacific-atoll:atoll-spring-service:assemble --no-daemon \
    # should BUILD SUCCESSFUL (no `bootRun` yet)
```

## Pre-flight: GCP OAuth client

The literal client id committed to
`examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml`
(Session E) is:

```
409252767812-c7vo1q1c1j241hr02j6igudks9b12bbv.apps.googleusercontent.com
```

Open
[Google Cloud Console → APIs & Services → Credentials](https://console.cloud.google.com/apis/credentials)
and verify the OAuth client with that ID has, **before
you click anything locally**:

1. **Application type = "Web application"**.
2. **Authorized JavaScript origins** includes all of:
   - `http://localhost:5174` (Vite dev server, loopback name)
   - `http://127.0.0.1:5174` (Vite dev server, loopback IP;
     `vite.config.ts` binds to `127.0.0.1` so this is the
     actual URL of the SPA)
   - `https://dev.archipelago-architecture.com:8443`
     (Step 6 real-hostname path through `examples/pacific-atoll/dev-proxy`;
     Google requires HTTPS on non-loopback origins)
3. **Authorized redirect URIs = empty** (the `flow: 'implicit'`
   GIS path doesn't need one).
4. **OAuth consent screen status**: if "Testing", add the
   Google account you'll sign in with under **Test
   users**. If "In production", any account works.

If `http://127.0.0.1:5174` is missing from #2, GIS refuses
to issue a credential and the popup shows "Error: invalid_request".
This is the **single most common** first-attempt failure.

## Pre-flight: network

The BFF validates ID tokens against Google's published JWKS
(`https://www.googleapis.com/oauth2/v3/certs`) on every
`AuthenticationFilter` invocation. There is no JWKS cache
(Session H's TODO). Verify:

```bash
curl -sS -o /dev/null -w "%{http_code}\n" \
    https://www.googleapis.com/oauth2/v3/certs
# Expected: 200 (offline laptops fail here)
```

If your environment proxies HTTPS through a corporate
MITM, the `:google` provider's JWKS fetch returns a
chain that fails Java's default truststore validation.
In that case you must add the proxy's CA to the JVM's
truststore (`-Djavax.net.ssl.trustStore=…`).

## Bring-up

### Step 1 — Boot the BFF

```bash
# Terminal 1
cd /Users/treemark/Development/git-repos/archipelago-architecture
./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun \
    --args='--server.port=8090'
```

Or, in the IDEA, run the
`.run/PacificAtollAtollExampleApplication.run.xml`
config (it bakes in `--server.port=8090`). Wait for
`Tomcat started on port(s): 8090`.

### Step 2 — Verify the auth surfaces (pre-flight curl)

```bash
# /api/atoll/config — must surface the committed client-id
curl -sS http://localhost:8090/api/atoll/config
# Expected: {"googleClientId":"409252767812-c7vo1q1c1j24…apps.googleusercontent.com"}

# /api/auth/me — anonymous must 401
curl -sS -w '\nHTTP %{http_code}\n' http://localhost:8090/api/auth/me
# Expected:
#   {"error":"unauthenticated","message":"Authentication is required","reason":"missing",…}
#   HTTP 401

# /api/atoll/remotes — manifest (SPA reads for sender allow-list)
curl -sS http://localhost:8090/api/atoll/remotes
# Expected:
#   [{"id":"seashellIsland","baseUrl":"http://localhost:5173/","label":"Seashell island","pathPrefix":"/seashell"}]
```

If `/api/atoll/config` is **not 200** or `googleClientId` is
`null`, the SPA's `<GoogleAuthProvider>` mounts with empty
`clientId` and GIS refuses to render the "Sign in with
Google" button. **Stop and fix the BFF before continuing.**

### Step 3 — Boot the SPA

```bash
# Terminal 2
./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmDev
```

Vite serves on `http://127.0.0.1:5174/`. Open it in the
browser.

---

## Blank-page diagnostic tree (`127.0.0.1:5174/` resolves but renders empty)

Most-reported first-attempt failure. Walk this tree in
order — most common causes first. **Important: a true
"blank page" is rare in this codebase**. Usually the
failure surface renders *something* (a static
`<pre class="atoll-boot-error">`, a Vite overlay, or a
console exception); use that signal first.

### B1. Did Vite serve the index.html?

```bash
curl -sS http://127.0.0.1:5174/ | head -40
# Expected: HTML with <div id="root"></div> + a
# <script type="module" src="/src/main.tsx"></script>.
```

If the response is **HTTP 404**: Vite isn't running on
`:5174`. Check the gradle terminal for the actual port +
address. If something else is on `:5174` (a stale Vite
from another session), kill it.

### B2. Is there a static `<pre class="atoll-boot-error">` instead of a blank?

Per Session E's `main.tsx` failure path: if `getAtollConfig()`
rejects, the catch block renders the error message into
`#root` as a static `<pre>`. **This is the SPA working
correctly** — surfacing a BFF-side problem. Read the
message:

- `Failed to load atoll chrome configuration: getAtollConfig: network failure fetching /api/atoll/config: …` — Vite proxy can't reach `:8090`. Is the BFF listening on 8090?
- `Failed to load atoll chrome configuration: getAtollConfig: /api/atoll/config returned 401 …` — the BFF's `SecurityFilterChain` doesn't allowlist `/api/atoll/config` (regression; Session E added this).
- `Failed to load atoll chrome configuration: getAtollConfig: /api/atoll/config returned 503 …` — BFF is up but crashing on the call. Check the BFF log.

### B3. DevTools Console — what exception fires?

Open DevTools → Console. Most common first-load errors:

1. **`Failed to resolve import 'archipelago-architecture-core-react-authentication'`** — `pnpm install` hasn't linked the local lib. Run `./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmInstall` then restart `pnpmDev`.
2. **`Cannot read properties of undefined (reading 'useState')`** — `link:`-isolation dual-React-copy. `vite.config.ts:105-112` lists `react`, `react-dom`, `react-dom/client`; if the `optimizeDeps.include` list was changed and any of those is missing, this fires.
3. **`Vite-overlay "Failed to fetch dynamically imported module"`** — HMR cache rot. `rm -rf node_modules/.vite`, restart.
4. **`throw` from `getElementById('root') ?? throw`** — `index.html` is missing `<div id="root">`. Inspect `examples/pacific-atoll/atoll-react-ui/index.html`.
5. **`Uncaught Error: Google OAuth components must be used within GoogleOAuthProvider`** — structural-ordering bug in
   [`core/react/authentication/google/src/GoogleAuthTokenProvider.tsx`](../../core/react/authentication/google/src/GoogleAuthTokenProvider.tsx).
   The framework's `<GoogleAuthProvider>` ran the
   `useGoogleLogin()` call (from `@react-oauth/google`) at
   its outer scope, while `<GoogleOAuthProvider>` only
   rendered later in the same component's JSX. React
   evaluates a component's hooks before the JSX it returns,
   so the SDK's context-ancestor check failed and threw.
   Fixed by splitting `<GoogleAuthProvider>` into an outer
   `<GoogleOAuthProvider>` wrapper + a private inner
   component that runs the hook. See
   [`atoll-integration-step3-googleoauth-context-order-fix.md`](atoll-integration-step3-googleoauth-context-order-fix.md).
   Lock-in: 2 new structural-mount Vitest cases in
   `core/react/authentication/google/src/test/GoogleAuthProvider.test.tsx`.

### B4. DevTools Network tab — does `/api/atoll/config` complete?

- **200 + body has `googleClientId: "409252767812-..."`**: SPA's `<GoogleAuthProvider>` should render the chrome. If it still renders blank after this, the issue is downstream — add a temporary `console.log(config)` at the top of `main.tsx`'s `.then` block.
- **200 + body has `googleClientId: null`**: property binding regressed. Confirm `application.yml` has `client-id: 409252767812-c7vo1q1c1j24…apps.googleusercontent.com`.
- **404 / 5xx**: BFF didn't register `AtollConfigController`. Check the BFF log for the controller registration on `/api/atoll`.

### B5. Did the SPA's chrome paint the AtollMenu + Sign in button?

```js
document.querySelector('.atoll-menu')              // exists?
document.querySelector('button.atoll-signin-slot') // exists?
```

If `.atoll-signin-slot` is missing, `<GoogleAuthProvider>`
didn't render its children. The cause is upstream — see
B3 (exception) or B4 (config miss).

### B6. If you see `<div>Chrome offline</div>` instead of the menu

The `<AtollMenu>` renders the atoll-menu--error variant
when `useIslandsState()` is in the `error` state (BFF
failure to resolve `/api/atoll/remotes`).
Parallel to B4 — `curl /api/atoll/remotes` separately
to see the failure.

---

## Sign-in happy path

Once the chrome paints and the "Sign in with Google"
button is present:

1. **Click the button.** The GIS popup opens. If you see
   `Error: invalid_request`, revisit Pre-flight §"GCP OAuth
   client" — most commonly the JS origin allow-list is
   missing `http://127.0.0.1:5174`.
2. **Pick a Google account.** The popup resolves; the SPA
   decodes the ID-token JWT, derives `AuthenticatedUser
   { id, provider: 'google', email, emailVerified,
   displayName, pictureUrl }` via `GoogleAuthTokenProvider`.
3. **Chrome swap.** `<Slot>` exchanges
   `<GoogleSignInButton>` → `<MePanel className="atoll-me-panel">`
   showing "Signed in as `<email>` — sign out".
4. **`/api/auth/me` round-trip.** **Note**: the SPA doesn't
   currently wire Bearer-injection middleware on
   `api/client.ts` (Session 7 lands the generated client
   with built-in auth headers); until then, the round-trip
   is verifiable only via `curl`:

   ```bash
   # Acquire the ID-token from DevTools (Application →
   # Local Storage → @react-oauth/google's key, or from
   # the SPA's `__react_oauth_…` storage entry).
   TOK='<paste JWT here>'
   curl -sS -H "Authorization: Bearer $TOK" \
       http://localhost:8090/api/auth/me
   # Expected: {"id":"...","provider":"google","email":"you@...","emailVerified":true,...}
   ```

5. **Sign out.** Click "sign out" in `<MePanel>`. The
   chrome swaps back to `<GoogleSignInButton>`. Cached
   Bearer flushes (`AuthContext.setBearer(null)`).

## Bearer-round-trip validation — negative tests

| Scenario | Action | Expected HTTP | Expected body |
|----------|--------|---------------|---------------|
| Missing bearer | `curl /api/auth/me` (no header) | 401 | `{"error":"unauthenticated","reason":"missing",…}` |
| Malformed bearer | `curl -H 'Authorization: Bearer not-a-jwt'` | 401 | `{"error":"unauthenticated","reason":"malformed",…}` |
| Wrong issuer | Forge a JWT with `iss: bad.example.com`, signed by Google's published key | 401 | `{"error":"unauthenticated","reason":"issuer_invalid",…}` |
| Wrong audience | Self-sign a JWT with `aud: wrong.apps.googleusercontent.com` | 401 | `{"error":"unauthenticated","reason":"audience_invalid",…}` |
| Expired | Forge a JWT with `exp` 5 min ago, signed by Google | 401 | `{"error":"token_expired",…}` |
| Token-without-bearer-prefix | `curl -H 'Authorization: eyJ…'` (no "Bearer ") | 401 | `{"error":"unauthenticated","reason":"malformed",…}` |

The atoll's Java-side IT (`PacificAtollSecurityIT`) covers
the same catalogue with a self-signed keypair pinned via
`TokenVerifier.Builder#setPublicKey(PublicKey)` — see the
dev-log entry's verification section.

## Acceptance criteria

The path is **GO** if, at minimum:

- Bring-up §1–3 pass without manual intervention.
- `curl /api/atoll/config` returns the committed client-id.
- The browser at `http://127.0.0.1:5174/` shows the atoll
  chrome (sign-in button + empty menu).
- A real Google sign-in (with the test account above)
  succeeds; `<MePanel>` renders the user's email.
- `curl -H "Authorization: Bearer $TOK" /api/auth/me`
  returns 200 + the JWT claim JSON.
- Sign-out reverts the chrome to `<GoogleSignInButton>`.
- Negative Bearer tests return 401 with the expected
  reason code.

It is **NO-GO** if the session is offline (JWKS
unreachable) or the GCP OAuth client doesn't include the
loopback origin.

## Common failure modes (ranked)

| Symptom | Likely cause | Fix |
|---------|--------------|-----|
| GIS popup: `Error: invalid_request` | OAuth client's Authorized JavaScript origins lacks `http://127.0.0.1:5174` | Add it in GCP console → Credentials |
| GIS 403 on a real hostname (`Origin not allowed for the given client ID`) | OAuth client's Authorized JavaScript origins lacks the HTTPS variant of the loopback-resolving subdomain (Google's `/auth/branding` consent-screen domains can't represent IP+port, so loopback falls off the sync) | Add `https://dev.archipelago-architecture.com:8443` to GCP OAuth client JS origins; run mkcert + nginx + `/etc/hosts` per `examples/pacific-atoll/dev-proxy/README.md` |
| GIS popup: `Error: redirect_uri_mismatch` | Someone set Authorized redirect URIs; using `code` flow inadvertently — out of scope; current code uses `flow: 'implicit'` | Remove the URI list or reset OAuth client type to "Web application" without redirect URIs |
| SPA `<MePanel>` doesn't render after sign-in | `<GoogleAuthTokenProvider>` failed to push `user` | Check console for `@react-oauth/google` errors |
| `curl /api/auth/me` returns 401 with a valid Bearer | JWKS network failure; or token's `aud` doesn't match `client-id` | Verify network egress to Google; verify `aud` matches `client-id` literally |
| BFF log: `TokenVerifier → JWKS fetch returned a chain that does not validate` | Corporate HTTPS MITM/CAs | Add JVM truststore, or use the local IT path |
| Sign-in succeeds, refresh, Bearer lost | `useGoogleLogin` doesn't re-cache on refresh | Expected behaviour; SPA needs a `silentSignIn` flow (Session 7+) |
| Vite "Blocked request. This host … is not allowed." page at the nginx-fronted URL (`https://dev.archipelago-architecture.com:8443/…`) | Vite's host-allow-list (engaged once `server.host: '127.0.0.1'` is set) only allows loopback names by default; nginx forwards the real-subdomain `Host` header and Vite rejects it | Add `server.allowedHosts: ['dev.archipelago-architecture.com']` to both `examples/pacific-atoll/atoll-react-ui/vite.config.ts` and `examples/seashell-island/react-ui/vite.config.ts` (Step 6-C); restart the two Vite dev servers |

## Out of scope on this branch

- **Session G** — `<BearerMessageReceiver>` integration on
  `examples/seashell-island`. Until then, no island SPA
  receives a Bearer via `postMessage`, and the atoll's
  `<BearerForwarder>` posts to zero iframes.
- **Session H** — JWKS caching, offline-laptop failure
  mode, dev-experience docs for the OAuth consent screen
  walkthrough.
- **Session 7** — `api/client.ts` Bearer-injection
  middleware on the SPA's generated client. Until then,
  Bearer round-trip is verifiable only via `curl`.

## See also

- [`authentication-atoll-integration-plan.md §F`](authentication-atoll-integration-plan.md) — the master plan's protocol formalisation scope.
- [`atoll-integration-session-f-bearer-across-iframe-protocol.md`](atoll-integration-session-f-bearer-across-iframe-protocol.md) — Session F's session-of-record (Phases 1–3).
- [`documentation/architecture/auth-bearer-across-iframe.md`](../../documentation/architecture/auth-bearer-across-iframe.md) — the protocol doc (wire format, validation, threat model).
- [`core/spring/authentication/google/README.md`](../../core/spring/authentication/google/README.md) — the Google provider's contract surface.
- [`examples/pacific-atoll/README.md`](../../examples/pacific-atoll/README.md) — the atoll-level bring-up + port-allocation notes.
