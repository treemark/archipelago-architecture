# Pacific-atoll Session E — Federation runtime `type: 'module'` mismatch — open 2026-10-19

## Status

In progress. This session picks up where Session D left
the RUNTIME-001 symptom unresolved at the user-side
click-through. Session D's split-MF-runtime-version fix
was necessary but not sufficient: the host's
`init({ remotes: [{ name: 'seashell', entry: url }] })`
call did not declare a `type`, so the MF 2.9.2 runtime
defaulted to `type: 'global'` (legacy script-style) and
tried to load the Vite-emitted ESM `remoteEntry.js` as a
classic `<script>` — triggering a browser-level
`Uncaught SyntaxError: Cannot use import statement
outside a module`, which the runtime then surfaced as
RUNTIME-001 with the same `remoteEntryKey: 'seashell'`
seen throughout the chain.

The runtime-version split (Session D's fix) is still
correct and necessary; Session E is one layer above it
in the same RUNTIME-001 surface.

## What's already known (Session C + D + this session's diagnostic)

- The BFF `GET /api/atoll/remotes` returns the
  `seashellIsland` `IslandDescriptor` row.
- Both Vite dev servers pre-bundle
  `@module-federation+runtime@2.9.2` (Session D fix:
  removed `@module-federation/enhanced@^0.6.0` from
  seashell-island devDeps; bumped pacific-atoll's
  `@module-federation/runtime` from `^0.6.0` to
  `^2.9.0`).
- `./gradlew
  :examples:pacific-atoll:atoll-react-ui:assemble
  :examples:seashell-island:react-ui:assemble` is
  green on both sides with the 2.9.x stack.
- CORS on `localhost:5173/remoteEntry.js` is correct
  (`Access-Control-Allow-Origin: *` from Vite's
  `cors: true`).
- The Chrome console surfaces two errors at the
  click-through (recorded by the user at ~16:50 EDT,
  post-Session-D):

```
localhost:5173/remoteEntry.js:10
  Uncaught SyntaxError: Cannot use import statement outside a module
chunk-B7VAMJ3U.js?v=04b6055f:903
  Uncaught Error: [ Federation Runtime ]:
    Failed to get remoteEntry exports. #RUNTIME-001
    args: {"remoteName":"seashell",
           "remoteEntryUrl":"http://localhost:5173/remoteEntry.js",
           "remoteEntryKey":"seashell"}
```

followed by the React component stack that surfaces a
`<RemoteError message="Couldn't load this island" />`
from the atoll's federation chrome.

## Root cause (this session's finding)

The MF 2.9.2 runtime's
[`runtime-core/dist/constant.js:3`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/constant.js)
sets `DEFAULT_REMOTE_TYPE = "global"` (legacy var-style
script). The runtime's
[`runtime-core/dist/remote/index.js:348`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/remote/index.js)
applies it: `if (!remote.type) remote.type = DEFAULT_REMOTE_TYPE;`.

In the host's `RemoteMount.tsx:73-77` (current
pre-Session-E state) the `remotes[]` element does not
specify `type`:

```ts
init({
    name: 'atoll',
    remotes: [{ name: scope, entry: url }],
    shared: federationSharedForRuntime,
});
```

So `remote.type` defaults to `"global"`. The runtime's
load route in
[`runtime-core/dist/utils/load.js:115`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/utils/load.js)
then takes the `loadEntryScript(...)` branch:

```js
return loadEntryScript({
    entry,
    globalName,
    name,
    ...
```

which calls

```js
loadScript(url, { attrs: {}, createScriptHook: ... })
    .then(() => handleRemoteEntryLoaded(name, globalName, entry), ...);
```

`loadScript` is implemented as a classic
`<script src="...">` inject (no `type="module"`). The
browser parses `http://localhost:5173/remoteEntry.js` as
a classic script. Line 9–10 of that file contains
`import {init as runtimeInit, loadRemote} from
"/node_modules/.vite/deps/@module-federation_runtime.js?v=...";`
— an ESM `import` statement that's illegal in classic
scripts. **The SyntaxError at line 10 is the first error
in the chain.**

When `loadScript` resolves (it doesn't fail on the parse
error; it's a script-load not a script-parse error in
the federation runtime's view), the runtime then calls
`handleRemoteEntryLoaded(...)`, which queries
`getRemoteEntryExports('seashell', 'seashell')`. That
function reads `CurrentGlobal['seashell']` (i.e.,
`globalThis.seashell`) at
[`runtime-core/dist/global.js:126-132`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/global.js):

```js
const getRemoteEntryExports = (name, globalName) => {
    const remoteEntryKey = globalName || `__FEDERATION_${name}:custom__`;
    return { remoteEntryKey, entryExports: CurrentGlobal[remoteEntryKey] };
};
```

The script that should have populated `globalThis.seashell`
failed to parse, so `entryExports = undefined`. The runtime
throws RUNTIME-001 at
[`runtime-core/dist/utils/load.js:64-71`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/utils/load.js):

```js
function handleRemoteEntryLoaded(name, globalName, entry) {
    const { remoteEntryKey, entryExports } = getRemoteEntryExports(name, globalName);
    if (!entryExports) error(RUNTIME_001, runtimeDescMap, {
        remoteName: name, remoteEntryUrl: entry, remoteEntryKey
    });
    return entryExports;
}
```

The args match what the user reported exactly:
`{"remoteName":"seashell",
"remoteEntryUrl":"http://localhost:5173/remoteEntry.js",
"remoteEntryKey":"seashell"}`.

## Why CORS is NOT the issue

`curl -H 'Origin: http://127.0.0.1:5174' http://localhost:5173/remoteEntry.js`
returns HTTP 200 with
`Access-Control-Allow-Origin: *` and
`Content-Type: text/javascript` (Vite's `cors: true` in
[the island's `vite.config.ts`](../../../examples/seashell-island/react-ui/vite.config.ts)).
The user also confirmed they fetched the JS string. The
script IS being downloaded by the browser. The failure
happens at parse time, not network time.

## The fix

The MF 2.9.2 runtime has an ESM-specific load branch in
[`runtime-core/dist/utils/load.js:22-63`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/utils/load.js)
— `loadEsmEntry({ entry, remoteEntryExports, name, getEntryUrl })` —
that uses dynamic `import()` instead of classic
`<script>` injection. The router in the same file
dispatches to `loadEsmEntry(...)` when
`isEsmRemoteType(type)` returns true (line 19):

```js
function isEsmRemoteType(type) {
    return type === "esm" || type === "module";
}
```

The host must declare `type: 'module'` (or `'esm'`) on
each Vite-emitted remote so the runtime routes through
the ESM load branch.

The SDK's `RemoteEntryType` accepts `'module'` at
[`sdk/dist/types/stats.d.ts:4`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+sdk@2.9.2/node_modules/@module-federation/sdk/dist/types/stats.d.ts):

```ts
type RemoteEntryType =
  | 'var' | 'module' | 'assign' | 'assign-properties'
  | 'this' | 'window' | 'self' | 'global' | 'commonjs'
  | 'commonjs2' | ...
  | string;
```

TypeScript's literal `'module'` is in the union and will
compile cleanly.

## Plan

One-line code change in
[`RemoteMount.tsx`](../../../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx):

```ts
remotes: [{ name: scope, entry: url, type: 'module' }],
```

Plus a JSDoc note in the file header documenting the
contract. Q-20 in
[`atoll-open-questions.md`](../atoll-open-questions.md)
§20 captures this for the open-questions log.

## Summary

### Step 1 — diagnostic probes — landed 2026-10-19.

Read-only Chrome console data (provided by user at
~16:50 EDT) plus server-side re-curl confirms the
root-cause narrative above.

## Recommended next steps

1. **`RemoteMount.tsx` edit** — add `type: 'module'`.
2. **`pnpmBuild` for the host** — confirm TypeScript
   accepts the literal.
3. **`assemble` for both modules** — confirm full TSC +
   Vite build green.
4. **User-side hard refresh** — verify the click-through
   loads seashell-island's `<HomePage />`.
5. **Q-20 close-out + Session E finalization**.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/pacific-atoll-session-E-type-module-mismatch.md` | 2026-10-19 17:00 | New — session-of-record for the `type: 'module'` fix. |
| (read-only) | 2026-10-19 17:00 | Diagnostic: Chrome console + server-side curl + runtime-core source inspection produced the root-cause narrative above. |

### Step 2 — `RemoteMount.tsx` edit — landed 2026-10-19 17:15.

[`RemoteMount.tsx`](../../../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx)
header JSDoc: appended a `Session E, 2026-10-19` paragraph
explaining the `type: 'module'` requirement for Vite-emitted
remoteEntry.js files. The new paragraph references the
two authoritative sources for the contract:
- `runtime-core/dist/constant.js`'s `DEFAULT_REMOTE_TYPE = "global"`
- `runtime-core/dist/remote/index.js`'s
  `if (!remote.type) remote.type = DEFAULT_REMOTE_TYPE`

and the SDK's `RemoteEntryType` union (which accepts
`'module'`).

In the body of `ensureScopeInitialized(...)`, the
`remotes[]` element gets a `type: 'module'` field plus
an in-line comment explaining the contract.

Before:
```ts
remotes: [{ name: scope, entry: url }],
```

After:
```ts
remotes: [{ name: scope, entry: url, type: 'module' }],
```

### Step 3 — TSC validation — landed 2026-10-19 17:20.

`./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmBuild` →
`BUILD SUCCESSFUL in 3s`. TypeScript accepts the
`type: 'module'` literal against the
`@module-federation/sdk`'s `RemoteEntryType` union
(verified by reading `sdk/dist/types/stats.d.ts:4`).

### Step 4 — full `assemble` for both modules — landed 2026-10-19 17:25.

`./gradlew :examples:pacific-atoll:atoll-react-ui:assemble
:examples:seashell-island:react-ui:assemble` →
`BUILD SUCCESSFUL in 11s`. tsc + Vite production build
both green. The seashell-island module is unchanged;
this confirms the producer side needs no edits.

### Step 5 — dev-server serves the update — landed 2026-10-19 17:28.

`curl http://127.0.0.1:5174/src/shell/RemoteMount.tsx`
returns the Vite-transpiled JS, and the relevant line
confirms the runtime-relevant string is present:

```
38:    remotes: [{ name: scope, entry: url, type: "module" }],
```

(Vite's JSX-style transpiler converts single quotes
in the TSX to double quotes in the served JS — runtime
type-check uses the literal string `'module'`/
`"module"`, both are semantically identical.)

The host's `:5174` Vite server's HMR picked up the
file change on save — no manual restart needed for
re-serving the new content (Vite's optimizer has
pre-bundled the unchanged deps). The host's
`_metadata.json` already points at
`.pnpm/@module-federation+runtime@2.9.2/...`.

### Step 6 — Q-20 close-out — landed 2026-10-19 17:30.

Q-20 in
[`atoll-open-questions.md`](../atoll-open-questions.md)
§20 flipped to "closed 2026-10-19 by Session E" with
the root-cause narrative and the fix line.
Chronology entry appended to
[`dev-log/atoll/README.md`](../README.md).

## Browser click-through (user-side close-out)

Hard refresh the browser at
`http://127.0.0.1:5174/seashell`. The live Vite dev
servers + BFF are still running.

Expected outcome:
1. SPA shell renders pacific-atoll's `<ShellFrame />`
   with the top-bar nav.
2. Direct navigation to `/seashell/*` → BFF manifest
   loader resolves `seashellIsland` → `<RemoteMount>`
   `init({ name: 'atoll', remotes: [{ name: 'seashell',
   entry: url, type: 'module' }], shared:
   federationSharedForRuntime })` → runtime routes
   through `loadEsmEntry(...)` → dynamic `import()` of
   `http://localhost:5173/remoteEntry.js` (ESM
   module script, no SyntaxError) → ESM module graph
   reconciles → `loadRemote('seashell/HomePage')`
   resolves → seashell-island's `<HomePage />` renders
   inside pacific-atoll's `<Outlet />`.
3. Console clean: no `Uncaught SyntaxError`, no
   RUNTIME-001, no `<RemoteError message="Couldn't
   load this island ...">`.

## Recommended next steps

1. **User-side hard-refresh close-out** at
   `http://127.0.0.1:5174/seashell` to confirm
   seashell-island's `<HomePage />` now renders
   inside pacific-atoll's `<Outlet />` with a clean
   console.
2. **Vitest suite** for the federation chrome — add
   a structural pin-equivalence check that asserts
   both `package.json` peer/dep config (Runtime 2.9.x
   on host, Vite plugin's transitive 2.9.x on island,
   no `@module-federation/enhanced`) AND the
   `type: 'module'` literal in the `remotes[]`
   `init()` call.
3. **Production SSM path** (carried over): Q-2's
   production arm replaces the BFF's YAML binder
   with an SSM Parameter Store lookup behind the
   same `GET /api/atoll/remotes` URL.
4. **Atoll-shaped `AuthProvider`** (carried over):
   `dev-log/authentication/`.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/pacific-atoll-session-E-type-module-mismatch.md` | 2026-10-19 17:00 | New — session-of-record for the `type: 'module'` fix. |
| (read-only) | 2026-10-19 17:00 | Diagnostic: Chrome console + server-side curl + runtime-core source inspection produced the root-cause narrative above. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx` | 2026-10-19 17:15 | Header JSDoc: append the Session E `type: 'module'` requirement paragraph + the two-authority sources for the contract (runtime-core `constant.js`, runtime-core `remote/index.js`, sdk `types/stats.d.ts`). In the body of `ensureScopeInitialized(...)`, add `type: 'module'` to the `remotes[]` element. In-line comment captures the contract. |
| `dev-log/atoll/atoll-open-questions.md` | 2026-10-19 17:00 / 17:30 | Q-20 opened with the Chrome-console evidence and the proposed fix; Q-20 → closed 2026-10-19 by Session E. |
| `dev-log/atoll/README.md` | 2026-10-19 17:30 | Session E chronology entry appended below Session D's entry. |
| `dev-log/atoll/pacific-atoll-session-C-bff-remote-discovery.md` | 2026-10-19 17:30 | Cross-reference row appended in the change-log pointing at Session E (chain Session C → Session D → Session E preserved). |
| `dev-log/atoll/pacific-atoll-session-F-exposed-module-shape.md` | 2026-10-19 18:00 | New — session-of-record for the layer-3 RUNTIME-001 surface (`exposedModule` shape — bare module name, not federation-manifest-key form). Cross-reference row pointing back at Session C / D / E preserved below. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx` | 2026-10-19 17:55 | Live source: `exposedModule="./HomePage"` → `"HomePage"` (SPA-side compose aligned with `manifest.js`'s `.`-prepend contract). Header JSDoc §33-55 captures the bug surface. HMR-pickup, no restart needed. |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-10-19 17:55 | Live source: `exposedModule: ./HomePage` → `exposedModule: HomePage`. Inline yaml comment lines 9-17 captures the contract. Requires `bootRun` restart (YAML is bound at Spring Boot startup). |
| `core/react/atoll/src/types.ts` | 2026-10-19 17:55 | Doc: `RemoteMountProps.exposedModule` JSDoc example `'./HomePage'` → `'HomePage'`; one-paragraph contract clarification + cross-ref `RemoteMount.tsx:140`. The lib's surface contract. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java` | 2026-10-19 17:55 | Doc: Java JSDoc on `exposedModule` field — example `"./HomePage"` → `"HomePage"`; one-paragraph contract clarification. Record shape (6 fields) unchanged. |
| `core/spring/atoll/README.md` | 2026-10-19 17:55 | Doc: consumer-pattern YAML example block (`exposed-module: ./HomePage` → `exposed-module: HomePage`; inline yaml comment captures the contract). |
| `core/react/routing/README.md` | 2026-10-19 17:55 | Doc: RouteRegistry example block — `exposedModule="./HomePage"` → `"HomePage"`. |
| `dev-log/atoll/atoll-open-questions.md` | 2026-10-19 17:55 / 18:00 | Q-21 opened with the Chrome-console evidence and the two-file fix; Q-21 → closed 2026-10-19 by Session F. |
| `dev-log/atoll/README.md` | 2026-10-19 18:00 | Session F chronology entry appended below Session E's entry. |