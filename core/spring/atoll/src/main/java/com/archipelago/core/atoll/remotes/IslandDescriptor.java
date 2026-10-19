package com.archipelago.core.atoll.remotes;

/**
 * The single POJO the BFF returns to the SPA about each island the
 * atoll hosts. Bound from the consumer's {@code application.yml}
 * {@code atoll.islands:} block via {@link AtollRemotesProperties};
 * serialized as JSON for {@code GET /api/atoll/remotes}.
 *
 * <p>The SPA's chrome uses this record to render the atoll menu
 * ({@code label} + {@code pathPrefix}) and to mount each hosted
 * island in an iframe via the atoll-shape {@code <IslandMount>}
 * component ({@code id} for caller-side lookup from the
 * {@code RouteRegistry}; {@code baseUrl} for the iframe's
 * {@code src}). The BFF never inspects these fields beyond
 * deserialization; the BFF is a configuration relay, not an
 * iframe host. The host lives in the SPA's chrome.
 *
 * <h2>Fields</h2>
 * <ul>
 *   <li>{@code id} — the consumer-facing identifier; matches a row
 *       in the host's route table. The SPA's chrome references
 *       the iframe mount by this id (e.g.
 *       {@code "<IslandMount id=\"seashellIsland\" baseUrl=\"...\" />"});
 *       it is the only handshake between the host's route table
 *       and the BFF's manifest. Replaces the federation-shaped
 *       {@code name} field from the pre-MVP shape (Session J
 *       lines 132-141; K.1 drops the legacy field because this
 *       repo is the only consumer of the framework today).</li>
 *   <li>{@code baseUrl} — the URL the iframe mounts as its
 *       {@code src} (e.g. {@code http://localhost:5173/} in dev).
 *       In dev this is the island's SPA dev server; in production
 *       it is the island's deployed SPA origin. Replaces the
 *       federation-shaped {@code url} field (which used to point
 *       at the island's {@code remoteEntry.js}); the new semantic
 *       is a real page URL, not a federation module URL.</li>
 *   <li>{@code label} — the human-readable label rendered in
 *       the atoll menu ({@code <NavLink>{label}</NavLink>}).
 *       This is the only field the SPA's chrome UI displays;
 *       every other field is consumed by the chrome's
 *       iframe-mount plumbing.</li>
 *   <li>{@code pathPrefix} — the URL path under which the
 *       atoll hosts the island (e.g. {@code "/seashell"}). The
 *       SPA's {@code <NavLink to>} uses
 *       {@code ${pathPrefix}/...}; the atoll's
 *       {@code react-router-dom} route table mounts the
 *       iframe at {@code ${pathPrefix}/*}.</li>
 * </ul>
 *
 * <p>Why all four live in the same record: the SPA's chrome
 * needs all four to render a menu link AND mount the iframe.
 * Splitting them across two records would require the chrome
 * to make two BFF round-trips per island. Single record,
 * one round-trip.
 */
record IslandDescriptor(
    String id,
    String baseUrl,
    String label,
    String pathPrefix
) {
}