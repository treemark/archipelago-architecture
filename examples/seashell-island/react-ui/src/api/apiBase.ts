// src/api/apiBase.ts — the seashell BFF's production URL prefix.
// The BFF runs with `server.servlet.context-path: /seashell`, so
// its API lives at `/seashell/api/**` on the apex, framed or not.
// Derived from Vite's `base` (`/seashell/`) so SPA and BFF share
// one mount path; no proxy remapping, no standalone branch.

/** `/seashell` — `import.meta.env.BASE_URL` minus trailing slash. */
export const API_BASE: string = import.meta.env.BASE_URL.replace(
    /\/+$/,
    '',
);

/** Prefixes an absolute BFF path, e.g. `/api/hello`. */
export function apiPath(path: string): string {
    return `${API_BASE}${path}`;
}
