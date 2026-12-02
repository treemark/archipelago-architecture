// core/react/authentication/google — typed client surface
// for the framework's google-auth-shape BFF endpoint
// `GET /api/auth/google/config`. This module is the
// React-tier mirror of the JVM-side
// `com.archipelago.core.authentication.google.config.GoogleAuthenticationConfigurationController`
// (see `core/spring/authentication/google/.../GoogleAuthenticationConfigurationController`).
//
// Why this lives here (and not in each consumer's
// `src/api/generated/`):
//   - The framework's openapi-static-gen tooling emits
//     TS SDK functions into per-consumer
//     `src/api/generated/` paths. It cannot generate at
//     the library level: the JVM `*:openapi-emitter`
//     plugin extension that would snapshot a library's
//     spec without booting a service is out of scope
//     (see
//     `dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md`).
//   - For a single-endpoint, single-field case (this
//     endpoint returns `{googleClientId: string|null}`),
//     a hand-rolled interface in this lib is materially
//     simpler than per-consumer regeneration. The lib
//     becomes the canonical TS contract; consumers
//     `import { getGoogleAuthConfig } from
//     'archipelago-architecture-core-react-authentication-google'`
//     and call it.
//
// Sync invariant: the TS `GoogleAuthenticationConfiguration`
// interface below mirrors the JVM record
// `GoogleAuthenticationConfigurationResponse(String googleClientId)`.
// Per-field drift is caught at PR review (see the Session
// I dev-log for the cross-reference). When the JVM-side
// `*:openapi-emitter` plugin extension eventually lands,
// the hand-rolled interface can be replaced with a
// re-export from the codegen output without changing
// this lib's public signature.

// Response shape served by
// `GoogleAuthenticationConfigurationController.config()`.
// JS camelCase keys mirror Jackson's default field naming
// on JVM-side records.
export interface GoogleAuthenticationConfiguration {
    /**
     * OAuth 2.0 client ID for Google Identity Services.
     * `null` if the BFF's
     * `archipelago.security.google.client-id` property is
     * unset (scaffold state). The SPA renders an
     * "auth not configured" state in that case (the
     * `<GoogleAuthProvider>` mount short-circuits on null
     * per its documented contract).
     */
    googleClientId: string | null;
}

const DEFAULT_PATH = '/api/auth/google/config';

/**
 * Fetch the Google authentication configuration from the
 * BFF. Defaults to `GET /api/auth/google/config` and the
 * global `fetch`. The two trailing params (path, fetchFn)
 * are exposed for test injection — the production call
 * site uses the defaults exclusively.
 *
 * Errors:
 *   - network failure (e.g. BFF unreachable) → throws with
 *     the cause's message included;
 *   - non-2xx HTTP response → throws with the status and
 *     statusText included;
 *   - non-string `googleClientId` field in the body →
 *     coerced to `null` (SPA treats as "not configured");
 *   - empty-string `googleClientId` → coerced to `null`
 *     (the BFF's record-layer compact constructor coerces
 *     empty to `null` too; the SPA-side defence is for
 *     non-`pacific-atoll` BFFs that might serve a literal
 *     `""`).
 */
export async function getGoogleAuthConfig(
    path: string = DEFAULT_PATH,
    fetchFn: typeof fetch = fetch,
): Promise<GoogleAuthenticationConfiguration> {
    let response: Response;
    try {
        response = await fetchFn(path);
    } catch (e) {
        throw new Error(
            `getGoogleAuthConfig: network failure fetching ${path}: ${
                e instanceof Error ? e.message : String(e)
            }`,
        );
    }
    if (!response.ok) {
        throw new Error(
            `getGoogleAuthConfig: ${path} returned ${response.status} ${
                response.statusText || '(no status text)'
            }`,
        );
    }
    const body = (await response.json()) as { googleClientId?: unknown };
    const raw = body.googleClientId;
    let googleClientId: string | null;
    if (typeof raw === 'string' && raw.length > 0) {
        googleClientId = raw;
    } else {
        // null, undefined, number, boolean, empty string, or
        // missing field all normalise to null. The SPA treats
        // "not configured" as a single state regardless of
        // the server's exact representation.
        googleClientId = null;
    }
    return { googleClientId };
}