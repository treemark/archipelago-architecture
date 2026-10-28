# Pacific-atoll Session I — Atoll/island coupling shifts from Module Federation to iframe (or web-component) mount + new framework value "Library version drift over central pinning" — open 2026-10-19

## Status

In progress. Picks up where Session H's `react-dom/client`
ESM fix landed (the layer-5 RUNTIME-001 surface closed) and
the user-side click-through surfaced the layer-6 surface
(`Element type is invalid. Received a promise that resolves
to: undefined. Lazy element type must resolve to a class or
function.`). The chain Sessions C → D → E → F → G → H has
been closing optimizer-crawl surfaces; the user called a
course change because the chain has no natural termination
— each "fix" surfaced the next layer.

Decision (this session, in plan-mode with the user
2026-10-19):
- The atoll/island coupling mechanism shifts from Webpack
  Module Federation to **iframe (or web-component) island-
  mount** hosted by the atoll's master SPA.
- A new framework value **"Library version drift over
  central pinning"** is added to
  [`documentation/architecture/fundamentals.md`](../../../documentation/architecture/fundamentals.md)
  §"Framework values" to formalize the principle that
  islands (at both the SPA tier and the BFF tier) own their
  library pins independently — the motivating reason for
  the coupling-mechanism shift.

Second follow-on (2026-10-19, plan-mode → act-mode with
the user): the user's structural discussion surfaced a
cross-tier rule — "tier boundaries are language
boundaries; cross-tier coupling goes through generators"
— and the explicit "no mixed languages in a module"
corollary. Codified as a second new framework value in
[`documentation/architecture/fundamentals.md`](../../../documentation/architecture/fundamentals.md)
§"Framework values", titled **"Generator-mediated
cross-tier coupling (single language per tier module)"**,
inserted between "Library version drift over central
pinning" and "TDD: integration tests within an island
over pure unit tests with mocks". The `Framework
opinion.` paragraph names the authority direction
explicitly: backend is the source of truth; frontend
consumes the generated native-language objects.

Effect on the J/K coupling-mechanism scope: the
recommended-next-steps list above is over-scoped for
Session J under this rule. Cross-island contracts no
longer land in a shared polygot module — each contract
lives in its feature-domain `core/<tier>/<horizontal>/`
module, and source-of-truth stays on the BFF (the
typescript-client-plugin generates the matching TS into
the SPA's own module). Concretely the user rejected the
cross-tier-direct-import option ("don't mix languages
within a module") and explicitly deferred scope-creep:
auth and alerts → future sessions; navigate → future
session; notification envelopes → scope-creep
(Option B2 from the discussion) → deferred. MVP for
the iframe-mount pivot shrinks to:

- `<IslandMount>` props shape (the host's coupling seam).
- `IframeSandboxSpec` (atoll-chrome sandbox defaults).
- BFF `GET /api/atoll/remotes` URL-shape change
  (`{ id, baseUrl }` instead of `{ scope, url: <remoteEntry.js> }`).
- Deprecation note on `core/react/atoll/src/federation-shared.ts`.

The postMessage envelope union and per-feature
`core/react/<horizontal>/` modules (authentication,
notifications, navigation) move out of MVP J and into
follow-on sessions.

## Why this session exists

The pressure wasn't a single bug — it was a pattern. Module
Federation's `core/react/atoll/src/federationShared` map
pinned every island (the host's chrome + every hosted
remote) to one React/MUI/Emotion/ReactRouter version set.
Any horizontal-feature change to that map became a
coordinated multi-island migration. Six sessions (C–H)
closed the optimizer-crawl surfaces that arise when two
build systems (Vite and Webpack-MF) try to walk the same
dep graph through a host/remote boundary; each fix
surfaced a new layer with no natural end. The user's
framing paraphrased: shared front-end logic is auth,
notifications, master frame, navigation — not literal
shared memory — and the framework goal is islands on
*different versions* of shared components, which MF's
shared-map actively suppresses.

The framework's "Modularity over monolithic" value says
islands are operationally independent. The new "Library
version drift over central pinning" value extends that to
library independence: an island owns its deploy *and* its
library pins.
## What this session commits to

### Deletable artifacts (target Session K)

| Artifact | Where | Why |
|---|---|---|
| `federation-shared.ts` canonical map | [`core/react/atoll/src/federation-shared.ts`](../../../core/react/atoll/src/federation-shared.ts) | The map's purpose was to pin shared MF runtime deps across host/remote; under iframe-mount each island owns its own React/MUI/Emotion pins. The map becomes a one-paragraph migration note then is removed. |
| `@module-federation/runtime` dep | [`examples/pacific-atoll/atoll-react-ui/package.json`](../../../examples/pacific-atoll/atoll-react-ui/package.json) | No MF runtime needed when islands are mounted as iframes. |
| MF-specific Vite plugin block (`@module-federation/vite`) | [`examples/pacific-atoll/atoll-react-ui/vite.config.ts`](../../../examples/pacific-atoll/atoll-react-ui/vite.config.ts) | Replaced by iframe-load. The seashell-island side keeps its federation plugin until Session L audits external MF consumers. |
| `optimizeDeps.include` entries for MF shared deps (`react`, `react-dom`, `react-dom/client`, `react/jsx-dev-runtime`, `react-router-dom`, `@module-federation/runtime`) | [`examples/pacific-atoll/atoll-react-ui/vite.config.ts`](../../../examples/pacific-atoll/atoll-react-ui/vite.config.ts) | Each island pre-bundles its own surface; the host pre-bundles only its chrome's deps. |

### Retained artifacts (no change)

| Artifact | Where | Why |
|---|---|---|
| `ShellFrame`, `AtollMenu` | `core/react/atoll/src/...` | The chrome's component chrome is unchanged; only the ship-channel changes. |
| `RemoteRegistry` interface, slim-frontend prop types | `core/react/atoll/src/...` | Type-only contract. |
| `RouteRegistry`, mountable shell, `<Outlet/>` + `<NavLink/>` patterns | `core/react/routing/src/...` | The hub's router integration is unchanged. |
| `AtollRemotesController` (`GET /api/atoll/remotes`) | `core/spring/atoll/...` | Already returns URLs, not MF scopes. The contract gets a tiny shape-change (see "Open Q-24" below). |
| `AuthenticationProvider` SPI + google consumer pattern | `core/spring/authentication/{root,google}/` | Each island's BFF consumes the SPI independently; the hub logs the user in once via the shared cookie domain, which the existing SPI is designed to support. |

### New artifacts (target Sessions J/K)

| Artifact | Where | Purpose |
|---|---|---|
| `<IslandMount>` component | `core/react/atoll/src/IslandMount.tsx` (new) | The hub's mount primitive. Renders a `loading="lazy"` iframe bound to a discovered URL, with `sandbox` defaults, a postMessage bridge, and a "loading…" placeholder. |
| Contract-only cross-island library | `core/react/atoll-contracts/` (new submodule) OR `core/react/atoll/contracts/` subfolder | Publishes the `postMessage` envelope shape (`{ kind, payload }`), the cookie-domain expectations, the iframe `sandbox` value. Type definitions only — no shared runtime. |
| New framework value | [`documentation/architecture/fundamentals.md`](../../../documentation/architecture/fundamentals.md) §"Framework values" | Codifies the principle that islands own their library versions independently. (Lands in this session.) |

## Open-Q placeholders (deferred to a follow-up session)

The session logs open-question placeholders here; Q-23
(Session H close-out) and Q-24 (coupling-mechanism
migration) are TBD in
[`dev-log/atoll/atoll-open-questions.md`](../atoll/atoll-open-questions.md)
for a follow-up session.

- **Q-23 — Session H user-click-through verification**
  (carry-over from Session H's recommended next step).
  Once the user clicks through `/` on the dev server with
  the Session-H `react-dom/client` fix in place, the
  layer-5 RUNTIME-001 surface is closed and Q-23 can be
  marked RESOLVED.
- **Q-24 — Atoll/island coupling mechanism migration from
  Module Federation to iframe/web-component** (new from this
  session). Captures: (a) the `<IslandMount>` API surface
  design, (b) the contract-only cross-island library shape,
  (c) the deprecation plan for
  `core/react/atoll/src/federation-shared.ts`, (d) the
  coupling-mechanism swap in pacific-atoll's `atoll-react-ui`,
  and (e) the federation-side cleanup in
  `examples/seashell-island/react-ui/`. Acceptance: a
  click-through on `http://127.0.0.1:5174/seashell/...`
  mounts seashell-island in an iframe inside the atoll
  chrome with no `@module-federation` dep resolved on
  either side.

(The actual edits to `dev-log/atoll/atoll-open-questions.md`
to add Q-23 and Q-24 are TBD in a follow-up session per
AGENTS.md §5 — this entry only cross-references the topics.)

## Recommended next steps

1. **Open Q-23 + Q-24 entries** in a follow-up session:
   appends Q-23 (close Session H's verification step from
   "TBD" to "RESOLVED" once the user confirms the click-
   through; or "OPEN" with a notes-only edit if the user
   prefers) and Q-24 (the coupling-mechanism migration
   outlined here).
2. **Draft `<IslandMount>` API surface** (Session J plan):
   the component props (URL, routeKey, sandbox default,
   postMessage whitelist), the bridge events, the loading
   placeholder, and the fallback behavior. Decision: iframe
   primary; web-component shell as a follow-up if the
   iframe boundary proves too constraining for the
   WAF/CSP corporates the framework may target.
3. **Draft the contract-only cross-island library shape**
   (Session J plan): the postMessage envelope types
   (`AtollNotificationEnvelope`, `AtollNavigateEnvelope`,
   `AtollAuthPingEnvelope`); the `CookieDomainSpec` shape
   (the `Domain=` attribute the hub BFF sets so all island
   BFFs read the same auth cookie); the `IframeSandboxSpec`
   shape.
4. **Deprecate `core/react/atoll/src/federation-shared.ts`**
   (Session K): replace its body with a one-paragraph
   "deprecated; see `<new contracts library>` for the new
   contract-only channel" note. Removal of the file itself
   follows when the contract library's publish is in place
   and zero importers remain.
5. **Swap the host's MF runtime for `<IslandMount>`**
   (Session K): delete `@module-federation/runtime` from
   `examples/pacific-atoll/atoll-react-ui/package.json`,
   remove the MF-specific Vite plugin block from
   `vite.config.ts`, and route
   `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx`
   through `<IslandMount>` (rename to `IslandMount`, or keep
   the existing name with the implementation swapped — TBD
   per Session J).
6. **Verify seashell-island continues to run standalone**: the
   island side keeps its federation plugin for now (so its
   `remoteEntry.js` endpoint still exists for any external
   consumer pinned to the old contract); once a Session-L
   audit confirms no external MF consumer remains, the
   island side drops the federation plugin too.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `documentation/architecture/fundamentals.md` | 2026-10-19 21:30 | Edited. New value "Library version drift over central pinning (limits cross-island blast radius)" inserted directly after "Consumer-isolation principle" (line 122 of the previous file) and before "TDD: integration tests…" (line 124 of the previous file). Both-tier claim (SPA + BFF) explicit. Cross-references the existing "Modularity over monolithic" and "Vertical features and horizontal features" values within the same section. |
| `dev-log/atoll/pacific-atoll-session-I-atoll-iframe-migration.md` | 2026-10-19 21:30 | New. Session-of-record for the atoll/island coupling-mechanism shift from Module Federation to iframe/web-component and the parallel framework-value addition in `fundamentals.md`. Cross-references the Sessions C→D→E→F→G→H chain (the optimizer-crawl pattern that surfaced the architectural pressure). |
| `dev-log/atoll/README.md` | 2026-10-19 21:30 | Appended a one-line Session-I entry to the chronology linking to this dev-log file. |
| `documentation/architecture/fundamentals.md` | 2026-10-19 23:00 | Edited (second pass this session, after the 21:30 "Library version drift" addition). New value **"Generator-mediated cross-tier coupling (single language per tier module)"** inserted between "Library version drift over central pinning" and "TDD: integration tests…". The `Framework opinion.` paragraph states the authority direction explicitly ("backend is the source of truth; frontend consumes the generated native-language objects") and the negative-form rule ("A `core/react/` module never `import`s a Java class; a `core/spring/` module never `import`s a TypeScript type."). Cross-references the new "Library version drift" value (immediately above) for the contract-only-seam pattern, plus the existing "Consumer-isolation principle" and "Functional organization over taxonomic organization" values. |
| `dev-log/atoll/pacific-atoll-session-I-atoll-iframe-migration.md` | 2026-10-19 23:00 | Edited (second pass). Status §"Decision" extended with a "Second follow-on" paragraph narrating the Generator-mediated value addition and its narrowing effect on Session J's scope (postMessage envelopes + auth/notifications/navigate modules all deferred; MVP reduces to <IslandMount> props + IframeSandboxSpec + BFF URL-shape change + federation-shared.ts deprecation note). Change log table appended with the 23:00 rows corresponding to this pass. |
| `dev-log/atoll/README.md` | 2026-10-19 23:00 | Appended a one-line sub-bullet under the Session I chronology entry, cross-referencing the same dev-log file's "Second follow-on" paragraph and noting the Generator-mediated value addition and the narrowed MVP scope for Session J. |

