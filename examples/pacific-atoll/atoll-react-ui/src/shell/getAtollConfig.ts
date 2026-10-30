// shell/getAtollConfig.ts — pacific-atoll's SPA-side fetcher
// for the atoll's public-by-design chrome configuration. The
// BFF-side endpoint lives at `GET /api/atoll/config` (see
// `core/spring/atoll/.../AtollConfigController`) and serves
// `googleClientId` (and future per-provider client ids) so
// the SPA can mount the framework's Google auth entry point
// without compiling any OAuth credential into the bundled
// TypeScript. Per the user-stated preference, all auth
// configuration lives in `application.yml`; this fetcher is
// the only crossing between the BFF config and the SPA
// runtime.
//
// Session E of
// `dev-log/authentication/authentication-atoll-integration-plan.md`.

/**
 * The shape returned by `GET /api/atoll/config`. Mirrors the
 * JVM-side `AtollConfigResponse(String googleClientId)`
 * record (Jackson serialises the camelCase field name as-is).
 */
export interface AtollConfig {
    /**
     * OAuth 2.0 client ID for Google Identity Services.
     * `null` if the BFF's `archipelago.security.google.client-id`
     * property is unset (scaffold state). The SPA renders an
     * "auth not configured" state in that case (see
     * `ShellFrame.tsx`'s `<Slot>` unread branch).
     */
    googleClientId: string | null;
}

const DEFAULT_PATH = '/api/atoll/config';

/**
 * Fetch the atoll's chrome configuration from the BFF.
 * Defaults to `/api/atoll/config` and the global `fetch`.
 * The two trailing params (path, fetchFn) are exposed for
 * test injection — the production call site uses the
 * defaults exclusively.
 *
 * Errors:
 *   - network failure (e.g. BFF unreachable) → throws with
 *     the cause's message included;
 *   - non-2xx HTTP response → throws with the status and
 *     statusText included;
 *   - non-string `googleClientId` field in the body → coerced
 *     to `null` (SPA treats as "not configured");
 *   - empty-string `googleClientId` → coerced to `null` (the
 *     BFF's record layer coerces empty input to `null` too;
 *     the SPA-side defence is for non-pacific-atoll BFFs that
 *     might serve a literal `""`).
 */
export async function getAtollConfig(
    path: string = DEFAULT_PATH,
    fetchFn: typeof fetch = fetch,
): Promise<AtollConfig> {
    let response: Response;
    try {
        response = await fetchFn(path);
    } catch (e) {
        throw new Error(
            `getAtollConfig: network failure fetching ${path}: ${
                e instanceof Error ? e.message : String(e)
            }`,
        );
    }
    if (!response.ok) {
        throw new Error(
            `getAtollConfig: ${path} returned ${response.status} ${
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
        // "not configured" as a single state regardless of the
        // server's exact representation.
        googleClientId = null;
    }
    return { googleClientId };
}
