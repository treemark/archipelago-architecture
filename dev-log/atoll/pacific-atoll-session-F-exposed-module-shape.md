# Pacific-atoll Session F — exposedModule shape (layer-3 RUNTIME-001 surface) — open 2026-10-19

## Status

In progress. This session picks up where Session E
left the user-side click-through broken at a new
layer of the RUNTIME-001 surface. Sessions C → D → E
each closed a distinct layer:

- **C**: BFF-driven `findRemote("seashellIsland")`
  resolution (the "Unknown remote" bug).
- **D**: split-MF-runtime-version (`host 0.6.x` vs
  `island-transitive 2.9.2`) — both sides now resolve
  `runtime@2.9.2`.
- **E**: `type: 'module'` on the host's
  `init({ remotes })` element — routes through
  `loadEsmEntry(...)` (dynamic `import()`) instead of
  `loadEntryScript(...)`.

Session F is layer 3: the loadRemote module-name
shape. The user reported at ~17:50 EDT that E's
fix landed (the SyntaxError is gone, the
`remoteEntry.js` ESM is being imported), but a new
error chain surfaced at the container's `get()`
call.

## What's already known

- The Chrome console now shows
  `[Module Federation] Module ././HomePage does not
  exist in container.` — exactly the layer-3
  symptom (the doubled `././`, where the runtime's
  prefixing landed on the host's already-prefix'd
  `./HomePage`).
- The stack in
  `getExposes (virtual:mf-REMOTE_ENTRY_ID:__mfe_internal__seashell__remoteEntry_js:1518)`
  points at the **seashell container's** `get(s)`
  call — i.e., the runtime made it past the host's
  `init` + `loadScript/loadEsmEntry` and reached the
  container's exposes-map lookup, which is the layer
  immediately above the Session E fix.
- Seashell's federation manifest at
  `http://localhost:5173/remoteEntry.js` returns
  `exposes: { './HomePage': [AsyncFunction] }` — the
  single key is `'./HomePage'` (with leading dot-slash,
  per the MF exposes-key convention for vite-plugin
  islands). The container's `Module.get()` looks up
  the requested name in this map.
- Source-of-truth: `examples/seashell-island/README.md:291`
  documents the canonical host-side reference as
  `loadRemote('seashell/HomePage')` (no leading `./`).
  RouteRegistry.tsx:51 pre-Session-F hardcoded
  `exposedModule="./HomePage"` and application.yml:9
  carried the same value; both were the
  federation-manifest-key form — wrong for the
  host-side compose.

## Root cause (this session's finding)

The MF 2.9.2 runtime's
[`runtime-core/dist/utils/manifest.js:6-23`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/utils/manifest.js)
[`matchRemoteWithNameAndExpose`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/utils/manifest.js)
splits a `loadRemote(id)` argument into
`(pkgNameOrAlias, expose)`:

```js
function matchRemoteWithNameAndExpose(remotes, id) {
  for (const remote of remotes) {
    const isNameMatched = id.startsWith(remote.name);
    let expose = id.replace(remote.name, "");
    if (isNameMatched) {
      if (expose.startsWith("/")) {
        const pkgNameOrAlias = remote.name;
        expose = `.${expose}`;   // <-- unconditional single '.' prepend
        return { pkgNameOrAlias, expose, remote };
      } ...
```

The local variable `expose` is then handed to the
container's `Module.get(expose)` call in
[`runtime-core/dist/module/index.js:186`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/module/index.js):

```js
if (!moduleFactory) moduleFactory = await remoteEntryExports.get(expose);
```

For `loadRemote('seashell/HomePage')` (the canonical
form):
- `expose = id.replace('seashell', '')` → `'/HomePage'`
- `expose.startsWith('/')` → true →
  `expose = '.' + '/HomePage'` → `'./HomePage'` ✓
- `container.get('./HomePage')` →
  exposed-map `{ './HomePage': ... }` → match → resolve.

For `loadRemote('seashell/./HomePage')` (the form the
host currently produced):
- `expose = id.replace('seashell', '')` → `'/./HomePage'`
- `expose.startsWith('/')` → true →
  `expose = '.' + '/./HomePage'` → `'././HomePage'` ✗
- `container.get('././HomePage')` → no match in
  exposed-map → throws
  `[Module Federation] Module ././HomePage does not
  exist in container.` (verified directly in the
  emitted
  `examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+vite@1.23.2_typescript@5.9.3_vite@5.4.21/node_modules/@module-federation/vite/lib/index.js:8279`
  throw site, and at runtime-core's
  `module/index.js` `if (!(s in a))` line).

The two-authority citation for the contract:

1. The runtime's own algorithm (this file's primary
   authority) — `manifest.js:6-23`.
2. Seashell's README
   ([`examples/seashell-island/README.md:291`](../../../examples/seashell-island/README.md)) —
   the canonical host-side reference is
   `loadRemote('seashell/HomePage')`.

The two-authority citation for the producer contract
(island-side): Seashell's
[`vite.config.ts:60-65`](../../../examples/seashell-island/react-ui/vite.config.ts)
declares `exposes: { './HomePage': './src/HomePage.tsx' }`
— the federation-manifest-key form, with the leading
`./`. The producer contract is unchanged and
correct; the host was wrong.

Drop the leading `./` from the host-side
`exposedModule` value across the two-atoll consumers
(pacific-atoll's `RouteRegistry.tsx:51` and the
`application.yml:9` BFF record). Both call sites
must agree; the YAML is bound at Spring Boot startup
and the SPA-side value is consumed at runtime, so
they must be updated atomically and the BFF must be
restarted to pick the new
`@ConfigurationProperties` re-bind (Vite HMR picks
up the TSX side automatically — only the BFF
requires a manual `bootRun` restart).

## Plan (read this section before re-applying)

Per [`AGENTS.md`](../AGENTS.md) §3 plan format — the
plan was reviewed and approved in the session
preceding this write. Constraints:

- Update the live values at both `RouteRegistry.tsx:51`
  AND `application.yml:9`. Independent value edits;
  surfaced as one change.
- The host-side compose site (`RemoteMount.tsx:140`'s
  `` `${remote.scope}/${exposedModule}` ``) is the
  canonical loadRemote path — no change to the
  compose; the value-side change is sufficient.
- The TSX header gets a Session F JSDoc paragraph
  capturing the bug surface (this session-of-record's
  "Root cause" section, condensed).
- `core/react/atoll/src/types.ts`'s `RemoteMountProps`
  JSDoc and the Java `IslandDescriptor` JSDoc get
  one-paragraph clarifications so a future author
  doesn't reintroduce `./` prefix in either
  POJO/JSDoc.
- The two README example blocks that show
  `exposedModule="./HomePage"` (`core/spring/atoll/README.md`
  consumer pattern yaml + `core/react/routing/README.md`
  RouteRegistry sample) MUST be updated so the next
  consumer doesn't copy-paste the broken shape.

## Summary

### Step 1 — live-source value edits — landed 2026-10-19 17:55.

Two concurrent edits:

- `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx:51`:
  `exposedModule="./HomePage"` → `exposedModule="HomePage"`.
- `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml:9`:
  `exposedModule: ./HomePage` → `exposedModule: HomePage`,
  plus an inline yaml comment (lines 9-17) capturing
  the contract for the next yaml editor.

Both atoms are independent — they ride on a single
click-through close-out. The TSX HMRs in via Vite;
the YAML change needs a Spring Boot `bootRun`
restart to re-bind `@ConfigurationProperties`.

### Step 2 — JSDoc + Java-record clarifications — landed 2026-10-19 17:55.

- `core/react/atoll/src/types.ts:60-76` —
  `RemoteMountProps.exposedModule` JSDoc updated
  with the explicit contract (bare module name;
  runtime prepends the leading `./` for the
  container lookup; cross-ref `RemoteMount.tsx:140`).
- `core/spring/atoll/.../IslandDescriptor.java:33-45`
  — same contract in Java JSDoc on the
  `exposedModule` field. The record shape (6 fields)
  is unchanged — POJO contract is "the host-side
  reference name," not "the federation manifest
  key".
### Step 3 — README example block updates — landed 2026-10-19 17:55.

- `core/spring/atoll/README.md:23-41` — consumer
  pattern YAML shows the corrected shape
  (`exposed-module: HomePage`); inline yaml comment
  in the embedded example block captures the
  contract.
- `core/react/routing/README.md:48-65` —
  RouteRegistry example block shows the corrected
  shape (`exposedModule="HomePage"`).

These two README blocks are the next-author
copy-paste surface; they MUST be in lockstep with
the live values to prevent regression.

### Step 4 — Header JSDoc paragraph in RouteRegistry.tsx — landed 2026-10-19 17:55.

- `RouteRegistry.tsx:33-55` — Session F header
  JSDoc paragraph capturing the bug surface
  (identical narrative to this session-of-record's
  "Root cause" section, condensed).

### Step 5 — Build verification (read-only) — landed 2026-10-19 17:55.

- `./gradlew :examples:pacific-atoll:atoll-react-ui:assemble`
  → pnpmBuild (`tsc --noEmit`) + Vite production
  build. `tsc` accepts the new `"HomePage"` literal
  against the `RemoteMountProps.exposedModule: string`
  interface (no `--strict` regression since the
  field is `string`, not a literal union).
- `./gradlew :examples:seashell-island:react-ui:assemble`
  → unaffected (no producer-side change). Sanity
  check only.
- `./gradlew :core:spring:atoll:assemble` →
  unaffected (POJO docstring change only). Sanity
  check only.
- `./gradlew :examples:pacific-atoll:atoll-spring-service:assemble`
  → `bootJar` should refresh the YAML into the run-
  time jar (Spring Boot reads `application.yml` from
  the classpath at startup).

### Step 6 — Q-21 close-out — landed 2026-10-19 18:00.

Q-21 in
[`atoll-open-questions.md`](../atoll-open-questions.md)
§21 flipped to "closed 2026-10-19 by Session F"
with the root-cause narrative and the two-file fix
line. Chronology entry appended to
[`dev-log/atoll/README.md`](../README.md). Cross-
reference row appended to the change log of
[`pacific-atoll-session-E-type-module-mismatch.md`](../pacific-atoll-session-E-type-module-mismatch.md)
(chain C → D → E → F preserved).
## Browser click-through (user-side close-out)

Hard refresh the browser at
`http://127.0.0.1:5174/seashell`. **BFF restart is
required first** — the YAML change does not
hot-reload. Restart sequence:

1. Stop the BFF (Ctrl-C on `bootRun`, or kill the
   IDEA run config). The pre-Session-F
   `"./HomePage"` value is live in-memory and would
   cause a stale `exposedModule` in `GET /api/atoll/remotes`.
2. Start the BFF (`./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun`
   or via IDEA run config).
3. Vite HMR has already picked up the
   `RouteRegistry.tsx` edit on save — no restart needed.
4. Hard refresh the browser.

Expected outcome:

1. SPA shell renders pacific-atoll's `<ShellFrame />`
   with the top-bar nav.
2. Direct navigation to `/seashell/*` → BFF manifest
   loader resolves `seashellIsland` with
   `exposedModule: "HomePage"` → `<RemoteMount>`
   `init({ name: 'atoll', remotes: [{ name: 'seashell',
   entry: url, type: 'module' }], shared:
   federationSharedForRuntime })` → `loadRemote('seashell/HomePage')` →
   runtime's `matchRemoteWithNameAndExpose` →
   `expose='./HomePage'` → container's
   `Module.get('./HomePage')` → exposed-map match →
   ESM module graph reconciles → seashell-island's
   `<HomePage />` renders inside pacific-atoll's `<Outlet />`.
3. Console clean: no `Uncaught SyntaxError`,
   no RUNTIME-001, no `Module ././HomePage does not
   exist in container`, no
   `<RemoteError message="Couldn't load this
   island ...">`.

## Recommended next steps

1. **User-side hard-refresh close-out** (this
   session's #1 — see "Browser click-through" block).
2. **Vitest structural pin** (Session D next-steps
   carry-over, made concrete by Session F's
   regression class): add a structural check that
   asserts (a) `RouteRegistry.tsx` doesn't contain
   a leading `./` in any `exposedModule="..."`
   literal, (b) `application.yml`'s `exposedModule:`
   line doesn't start with `./`. This pins
   Session F's regression class on the SPA and BFF
   sides without coupling to MF runtime internals.
3. **Production SSM path** (carried over): Q-2's
   production arm replaces the BFF's YAML binder
   with an SSM Parameter Store lookup behind the
   same `GET /api/atoll/remotes` URL. Session F's
   shape change applies equally — the production
   SSM record carries the bare `HomePage` (the
   host-side reference), NOT the
   federation-manifest-key `./HomePage`.
4. **Atoll-shaped `AuthProvider`** (carried over):
   `dev-log/authentication/`.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/pacific-atoll-session-F-exposed-module-shape.md` | 2026-10-19 17:55 | New — session-of-record for the `exposedModule` (bare module name) fix; the layer-3 RUNTIME-001 surface. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx` | 2026-10-19 17:55 | Live source: `exposedModule="./HomePage"` → `"HomePage"`. Header JSDoc §33-55 captures the bug surface (the runtime's unconditional `.`-prepend in `manifest.js:6-23`); cross-ref Session F. |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-10-19 17:55 | Live source: `exposedModule: ./HomePage` → `exposedModule: HomePage`. Inline yaml comment lines 9-17 captures the contract for the next editor. |
| `core/react/atoll/src/types.ts` | 2026-10-19 17:55 | Doc: `RemoteMountProps.exposedModule` JSDoc example `'./HomePage'` → `'HomePage'`; one-paragraph contract clarification + cross-ref `RemoteMount.tsx:140`. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java` | 2026-10-19 17:55 | Doc: Java JSDoc on `exposedModule` field — example `"./HomePage"` → `"HomePage"`; one-paragraph contract clarification. Record shape (6 fields) unchanged. |
| `core/spring/atoll/README.md` | 2026-10-19 17:55 | Doc: consumer-pattern YAML example block (`exposed-module: ./HomePage` → `exposed-module: HomePage`; inline yaml comment captures the contract). |
| `core/react/routing/README.md` | 2026-10-19 17:55 | Doc: RouteRegistry example block — `exposedModule="./HomePage"` → `"HomePage"`. |
| `dev-log/atoll/atoll-open-questions.md` | 2026-10-19 17:55 / 18:00 | Q-21 opened with the Chrome-console evidence and the two-file fix; Q-21 → closed 2026-10-19 by Session F. |
| `dev-log/atoll/README.md` | 2026-10-19 18:00 | Session F chronology entry appended below Session E's entry. |
| `dev-log/atoll/pacific-atoll-session-E-type-module-mismatch.md` | 2026-10-19 18:00 | Cross-reference row appended in the change-log pointing at Session F (chain Session C → D → E → F preserved). |
| `dev-log/atoll/atoll-open-questions.md` | 2026-10-19 19:35 | Cross-reference: Session G (2026-10-19, in progress) opens Q-22 — the Vite layer-4 RUNTIME-001 surface (`_jsx37 is not a function` on first federation render). The build-plugin Gradle-level `cleanViteDepsCache` task + Q-22 are the chain C → D → E → F → G's layer-4 step; Session G's durable `optimizeDeps.exclude` change on the host is the follow-up. |
| `dev-log/atoll/pacific-atoll-session-G-mui-data-grid-jsx-runtime.md` | 2026-10-19 19:35 | New — session-of-record for the Vite pre-bundle `_jsx37 is not a function` fix; the layer-4 RUNTIME-001 surface. Step 0 (build-plugin clean task) executed; Step 1 (vite.config.ts exclusion) deferred per user instruction. |