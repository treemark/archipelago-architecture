package com.archipelago.core.atoll.config;

/**
 * The single POJO the BFF returns to the SPA about the atoll's
 * public-by-design chrome configuration. Bound by
 * {@link AtollConfigController} and serialized as JSON for
 * {@code GET /api/atoll/config}.
 *
 * <p>SPA-side consumers read {@link #googleClientId} and feed
 * it into their framework auth entry point (the
 * {@code <GoogleAuthProvider clientId={...}>} descendant of
 * Google Identity Services). The BFF-side auth lib reads the
 * same source property ({@code archipelago.security.google.client-id})
 * to enforce the {@code aud} claim; both ends bind the same
 * value to keep Google's client-id handshake consistent
 * across tiers (per master plan Session E §D delta).
 *
 * <p>{@code googleClientId} is {@code null} both when the
 * property is missing from {@code application.yml} and when
 * it is bound to the empty string. SPA-side code distinguishes
 * "configured" (non-{@code null}) from "not configured"
 * ({@code null}); the {@code <GoogleAuthProvider>} mount
 * short-circuits on the latter so a fresh scaffold does not
 * blow up trying to talk to Google with no client.
 *
 * @param googleClientId  The OAuth 2.0 client ID issued by
 *                        Google Cloud Console (the same
 *                        value the BFF reads under
 *                        {@code archipelago.security.google.client-id}).
 *                        {@code null} if the property is
 *                        unset — SPA-side code must check for
 *                        {@code null} before mounting the
 *                        Google auth chrome.
 */
public record AtollConfigResponse(
    String googleClientId
) {

    /**
     * Compact constructor: normalises empty string to
     * {@code null} so the JSON payload's "unset" signal is
     * consistently {@code null} regardless of how the source
     * {@code @Value} default renders the missing property.
     * {@code ""} is a valid (if unusual) OAuth client ID
     * that would round-trip through Google with a rejection
     * error; treating it as "not configured" matches the
     * developer experience of "uncomment the property line
     * to enable".
     */
    public AtollConfigResponse {
        if (googleClientId != null && googleClientId.isEmpty()) {
            googleClientId = null;
        }
    }
}
