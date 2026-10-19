// federation-shared.ts — the canonical
// `@module-federation/vite` `shared` map (per Q15, closed
// 2026-10-07 in this session; see
// `dev-log/atoll/atoll-open-questions.md`).
//
// Before this session, the `federationShared` map lived in
// pacific-atoll's `vite.config.ts`. That worked as long as
// pacific-atoll was the only host. The moment a second
// consumer of the same map appeared (a second MF host, or a
// consumer island that wants to ship its own singleton
// declarations), the map would have to be duplicated, and
// silent React-instance mismatches would follow (each
// island ships its own React copy, hooks violations at the
// federation boundary). This lib moves the map to a
// single-source location that any island or atoll can
// import.
//
// Pacific-atoll's `vite.config.ts` imports this object and
// passes it to the federation plugin (or, for the host
// runtime, to `@module-federation/runtime`'s
// `init({ shared: ... })` call). When Session B lands
// (seashell-island as MF remote), the example's
// `vite.config.ts` imports the same object and passes it
// to its `federation({ shared })` call. The two sides MUST
// agree; this lib is the single source of truth.
//
// Today's map is the minimal starter: `react` and
// `react-dom` as singletons. Session 4 (mount seashell-
// island) may add `@tanstack/react-query` if seashell-island
// uses it at the federation boundary; the canonical
// addition lives here, not in any one consumer's
// `vite.config.ts`.

/**
 * The federation `shared` map. **Vite-plugin shape.**
 * Pass this to `@module-federation/vite`'s
 * `federation({ shared })` on the **island** side.
 * Top-level `singleton` + `requiredVersion` is the shape
 * the Vite plugin documents and consumes.
 *
 * For the **host** side (the host SPA calling
 * `@module-federation/runtime`'s `init({ shared })`),
 * use `federationSharedForRuntime` below — the runtime
 * API expects the same singletons but nested under a
 * `shareConfig` field.
 */
export const federationShared = {
    react: {
        singleton: true,
        requiredVersion: '^18.2.0',
    },
    'react-dom': {
        singleton: true,
        requiredVersion: '^18.2.0',
    },
} as const;

/**
 * The same singleton declarations as `federationShared`,
 * but in the **runtime-API shape** the
 * `@module-federation/runtime`'s `init({ shared })` call
 * site expects. The runtime type's `ShareArgs` (see
 * `@module-federation/runtime`'s `dist/src/type/config.d.ts:47-69`)
 * is `{ ShareConfig.sharedConfig.singleton, ... }` —
 * `singleton` and `requiredVersion` live nested under
 * `shareConfig`, not at the top level.
 *
 * Why two exports: the Vite plugin's
 * `federation({ shared })` (island-side) and the
 * runtime's `init({ shared })` (host-side) accept
 * different shapes — they coexist by design in MF 0.6,
 * but a consumer has to use the right shape for its
 * call site. Both call sites should draw from this
 * single lib so a future addition (e.g. `@tanstack/
 * react-query` as a singleton) lands in one place.
 *
 * Module Federation 0.6.0 type check: pass this to
 * `init({ shared })` and the runtime's
 * `formatShareConfigs(..., userOptions)` reads each
 * entry's `shareConfig.sharedConfig.singleton` and
 * `shareConfig.requiredVersion` (see
 * `@module-federation/runtime/dist/share.esm.js`
 * `formatShare`). Without this nested shape, the
 * runtime defaults `singleton` to `false` and the
 * federation becomes a duplicate-React setup
 * (singletons fail, two React instances coexist at the
 * boundary → `<RemoteMount>`'s runtime fails
 * `[Federation Runtime]: Failed to get remoteEntry
 * exports` (RUNTIME-001) because the remoteEntry's
 * `init(shared)` reconciliation diverges from the
 * host's expectations).
 */
export const federationSharedForRuntime = {
    react: {
        shareConfig: {
            singleton: true,
            requiredVersion: '^18.2.0',
        },
    },
    'react-dom': {
        shareConfig: {
            singleton: true,
            requiredVersion: '^18.2.0',
        },
    },
} as const;

/**
 * The TypeScript type of the `federationShared` map. Useful
 * when a consumer wants to extend the map (e.g., a future
 * atoll that needs to add an additional singleton) while
 * keeping the canonical entries intact.
 */
export type FederationShared = typeof federationShared;

/**
 * The TypeScript type of the `federationSharedForRuntime`
 * map. Same use case as `FederationShared` — extend-with-
 * canonical-intact — but exposing the runtime shape so
 * consumers extending the map can compose with the right
 * surface for their call site.
 */
export type FederationSharedForRuntime = typeof federationSharedForRuntime;