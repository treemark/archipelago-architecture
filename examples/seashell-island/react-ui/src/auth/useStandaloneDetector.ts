// src/auth/useStandaloneDetector.ts — boolean helper
// that reports whether the current SPA is running
// standalone (its `window.self === window.parent`) or
// mounted as an iframe child of some parent frame. Used
// by `HomePage.tsx`'s route-hash branch and (in
// Phase 3) by `main.tsx`'s boot sequence.
//
// Why per-consumer (not in `:core:react:authentication`):
// the question is a property of the document-load event,
// not of a React tree — there's no clean
// `<StandaloneBoundary>` rendering surface. A direct
// window comparison is the smallest seam. Cross-ref:
// `dev-log/authentication/atoll-integration-session-g-act2-...md`
// Phase 2.

/**
 * `true` when the SPA is running standalone
 * (`window.parent === window.self`), `false` when the
 * SPA loaded inside a parent frame (e.g. pac-atoll's
 * `<IslandMount>` iframe per the Bearer-across-iframe
 * protocol; see
 * `documentation/architecture/auth-bearer-across-iframe.md`).
 *
 * SSR-safe: returns `true` in a Node-rendered context
 * where `window` is undefined (most-conservative reading
 * — assume we own the page).
 */
export function isStandalone(): boolean {
    return (
        typeof window === 'undefined' ||
        window.parent === window.self
    );
}
