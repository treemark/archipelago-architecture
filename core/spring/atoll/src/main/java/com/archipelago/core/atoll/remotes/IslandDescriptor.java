package com.archipelago.core.atoll.remotes;

/**
 * The single POJO the BFF returns to the SPA about each island the
 * atoll hosts. Bound from the consumer's {@code application.yml}
 * {@code atoll.islands:} block via {@link AtollRemotesProperties};
 * serialized as JSON for {@code GET /api/atoll/remotes}.
 *
 * <p>The SPA's chrome uses this record to render the atoll menu
 * ({@code label} + {@code pathPrefix}) and to load the federation
 * remote ({@code scope} + {@code url} + {@code exposedModule}).
 * The BFF never inspects these fields beyond deserialization; the
 * BFF is a configuration relay, not a federation host. The
 * federation host lives in the SPA (the
 * {@code @module-federation/runtime} {@code loadRemote} call).
 *
 * <h2>Fields</h2>
 * <ul>
 *   <li>{@code name} — the consumer-facing name the atoll's
 *       federation chrome references (e.g. {@code "seashellIsland"}).
 *       Mirrors the SPA framework-level {@code RemoteEntry.name}
 *       field; both sides MUST agree.</li>
 *   <li>{@code scope} — the federation scope declared by the
 *       island's {@code vite.config.ts}
 *       ({@code federation({ name: 'seashell', ... })}). The
 *       SPA's {@code loadRemote} call is
 *       {@code ${scope}/${exposedModule}}.</li>
 *   <li>{@code url} — the URL of the island's
 *       {@code remoteEntry.js} (e.g.
 *       {@code http://localhost:5173/remoteEntry.js} in dev).
 *       In dev this is the SPA dev server; in production it's
 *       the island's deployed SPA origin.</li>
 *   <li>{@code exposedModule} — the federation scope's
 *       exposed-module name as the host passes it to
 *       {@code loadRemote('${scope}/${exposedModule}')}
 *       (e.g. {@code "HomePage"}). Bare module name, NOT
 *       the federation manifest key (the form the island
 *       side declares in {@code vite.config.ts}'s
 *       {@code exposes:} map — {@code "./HomePage"}). The
 *       MF 2.9.2 runtime's {@code matchRemoteWithNameAndExpose}
 *       prepends one {@code "."} to the post-{@code "/"}
 *       segment when computing the container's {@code get()}
 *       lookup key; the host MUST pass the bare name so the
 *       runtime's prepend produces the actual exposes-key
 *       (Session F, 2026-10-19).</li>
 *   <li>{@code label} — the human-readable label rendered in
 *       the atoll menu ({@code <NavLink>{label}</NavLink>}).
 *       This is the only field the SPA's chrome UI displays;
 *       every other field is consumed by the chrome's
 *       federation plumbing.</li>
 *   <li>{@code pathPrefix} — the URL path under which the
 *       atoll hosts the island (e.g. {@code "/seashell"}). The
 *       SPA's {@code <NavLink to>} uses
 *       {@code ${pathPrefix}/...}; the atoll's
 *       {@code react-router-dom} route table mounts the
 *       federation remote at {@code ${pathPrefix}/*}.</li>
 * </ul>
 *
 * <p>Why all six live in the same record: the SPA's chrome
 * needs all six to render a menu link AND mount the
 * federation remote. Splitting them across two records would
 * require the chrome to make two BFF round-trips per island.
 * Single record, one round-trip.
 */
record IslandDescriptor(
    String name,
    String scope,
    String url,
    String exposedModule,
    String label,
    String pathPrefix
) {
}