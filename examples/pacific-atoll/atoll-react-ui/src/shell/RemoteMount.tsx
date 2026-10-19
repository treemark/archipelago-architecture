// RemoteMount.tsx — pacific-atoll's federation host's
// runtime resolver. Lazily loads the named remote's
// exposed module via `@module-federation/runtime`'s
// `init` + `loadRemote`. Wraps the resolved component in
// `<Suspense>` (for the lazy load) and an
// `<ErrorBoundary>` (for load failures and runtime
// errors). Renders a `<RemoteError>` surface in both
// the unknown-remote and load-failed cases.
//
// The `RemoteMountProps` shape (the only public surface
// of this component's input) is imported from
// `core/react/atoll/` — the atoll-shape horizontal
// concern. The `findRemote(name)` call goes through
// pacific-atoll's `islands.ts` (the per-atoll
// concretion populated from the BFF's
// `GET /api/atoll/remotes` manifest).
//
// `init({ shared: federationSharedForRuntime })` is
// **required**. The canonical singleton map lives in
// `core/react/atoll/src/federation-shared.ts` (subpath-
// importable as
// `archipelago-architecture-core-react-atoll/federation-shared`)
// as `federationShared` (the Vite-plugin shape, used by
// islands) AND as `federationSharedForRuntime` (the
// runtime-API shape, used by hosts). Both map to the
// same singleton declarations (`react`/`react-dom`
// as singletons). The lib is the single source of
// truth — Q15 closes that the map MUST live in
// exactly one place. The authority for "host MUST
// pass `shared` to `init`":
//   * `core/react/atoll/src/federation-shared.ts:34-46`
//     JSDoc on `federationSharedForRuntime` — "use
//     this on the host side."
//   * `core/react/atoll/README.md:58-60` — the lib's
//     public doc states the same.
//   * `examples/seashell-island/react-ui/vite.config.ts:60-65`
//     — the island's federation plugin uses
//     `shared: federationShared` and the comment
//     explicitly notes the host MUST match.
// Omitting `shared` on the host side surfaces as
// `[Federation Runtime]: Failed to get remoteEntry
// exports` (Module Federation internal code
// RUNTIME-001 — the remoteEntry's `init(shared)` call
// inside the bundled federation runtime fails to
// reconcile shared modules and `getExports()` returns
// an empty/broken map). The pre-Session-C JSDoc on
// this file took the opposite view ("host does not
// need `shared`"); that JSDoc was incorrect, and is
// what this correction replaces. The shape mismatch
// between the Vite plugin's flat
// `{singleton, requiredVersion}` and the runtime's
// nested `{shareConfig: {singleton, requiredVersion}}`
// is documented in `federation-shared.ts`; both
// shapes draw from the same canonical singleton
// declarations.
//
// `init({ remotes: [{ name, entry, type: 'module' }] })`
// is **required for Vite-emitted remoteEntry.js files
// — Session E, 2026-10-19.** Without `type: 'module'`,
// the MF 2.9.2 runtime defaults `remote.type` to
// `"global"` (legacy var-style script — see
// `@module-federation/runtime-core/dist/constant.js`'s
// `DEFAULT_REMOTE_TYPE = "global"` and
// `runtime-core/dist/remote/index.js`
// `if (!remote.type) remote.type = DEFAULT_REMOTE_TYPE`).
// The runtime then routes the load through
// `loadEntryScript(...)`, which injects a classic
// `<script src="...">` (no `type="module"`). The
// browser parses the ESM `remoteEntry.js` as a classic
// script, fails on the first `import { ... } from
// "/node_modules/.vite/deps/..."` line with a SyntaxError;
// the runtime reads `globalThis.seashell` (the legacy
// var-style global the failed-to-parse script would
// have populated), finds `undefined`, and throws
// RUNTIME-001 — the symptom the user reported as
// `localhost:5173/remoteEntry.js:10 Uncaught
// SyntaxError: Cannot use import statement outside a
// module`. Passing `type: 'module'` makes the runtime
// route through `loadEsmEntry(...)` (dynamic `import()`
// — the ESM module graph). `RemoteEntryType` in
// `@module-federation/sdk`'s `dist/types/stats.d.ts`
// accepts the literal `'module'`:
//   `type RemoteEntryType = 'var' | 'module' | ... | string;`.
// The producer (Vite plugin side) does not need any
// matching change — `@module-federation/vite@1.x`
// emits an ESM entry by default. The asymmetry is
// exactly the bug surface Session E closes.

import { lazy, Suspense, type ComponentType } from 'react';
import { init, loadRemote } from '@module-federation/runtime';
import type { RemoteMountProps } from 'archipelago-architecture-core-react-atoll';
import { federationSharedForRuntime } from 'archipelago-architecture-core-react-atoll/federation-shared';
import { findRemote } from './RemoteRegistry';
import { RemoteError } from './RemoteError';
import { ErrorBoundary } from './ErrorBoundary';

// Track which federation scopes have been initialized.
// `@module-federation/runtime`'s `init(...)` is idempotent
// per scope, but tracking scopes locally keeps the
// `RemoteMount` calls cheap (no re-init on remount).
const initializedScopes = new Set<string>();

function ensureScopeInitialized(scope: string, url: string): void {
    if (initializedScopes.has(scope)) return;
    init({
        name: 'atoll',
        // type: 'module' selects the MF 2.9.2 runtime's
        // ESM load branch (loadEsmEntry → dynamic
        // import()). Omitting it defaults to
        // type: 'global' (legacy var-style script),
        // which classic-script-injects the Vite-emitted
        // ESM remoteEntry.js and triggers the
        // `Uncaught SyntaxError: Cannot use import
        // statement outside a module` error chain
        // documented in this file's header JSDoc and
        // session-E's session-of-record.
        remotes: [{ name: scope, entry: url, type: 'module' }],
        shared: federationSharedForRuntime,
    });
    initializedScopes.add(scope);
}

export function RemoteMount({
    remoteName,
    exposedModule,
}: RemoteMountProps) {
    const remote = findRemote(remoteName);
    if (!remote) {
        return (
            <RemoteError
                message={`Unknown remote "${remoteName}"`}
                onRetry={() => window.location.reload()}
            />
        );
    }

    const Component = lazy(async () => {
        ensureScopeInitialized(remote.scope, remote.url);
        const mod = (await loadRemote<{ default: ComponentType }>(
            `${remote.scope}/${exposedModule}`
        )) as { default: ComponentType } | undefined;
        if (!mod) {
            throw new Error(
                `loadRemote returned undefined for ${remote.scope}/${exposedModule}`
            );
        }
        return { default: mod.default };
    });

    return (
        <Suspense
            fallback={
                <div className="atoll-remote-skeleton">Loading…</div>
            }
        >
            <ErrorBoundary fallback={RemoteError}>
                <Component />
            </ErrorBoundary>
        </Suspense>
    );
}