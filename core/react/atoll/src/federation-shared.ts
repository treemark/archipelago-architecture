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
 * The federation `shared` map. Pass this to
 * `@module-federation/vite`'s `federation({ shared })` on
 * the **island** side, and to
 * `@module-federation/runtime`'s `init({ shared })` on the
 * **host** side. Both sides MUST agree; this lib is the
 * single source of truth.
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
 * The TypeScript type of the `federationShared` map. Useful
 * when a consumer wants to extend the map (e.g., a future
 * atoll that needs to add an additional singleton) while
 * keeping the canonical entries intact.
 */
export type FederationShared = typeof federationShared;