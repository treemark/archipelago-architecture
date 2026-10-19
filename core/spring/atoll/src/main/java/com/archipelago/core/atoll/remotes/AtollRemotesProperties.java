package com.archipelago.core.atoll.remotes;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Configuration properties for the islands the atoll hosts.
 * Bound from the consumer's {@code application.yml}
 * {@code atoll.islands:} block.
 *
 * <p>The consumer (e.g. pacific-atoll) declares one
 * {@link IslandDescriptor} entry per hosted island; the
 * auto-configured {@link AtollRemotesController} exposes the
 * bound list as {@code GET /api/atoll/remotes}.
 *
 * <h2>Why this lives in {@code core/spring/atoll/}</h2>
 * Per the framework's consumer-isolation principle (see
 * {@code documentation/architecture/fundamentals.md}
 * §"Consumer-isolation principle"), the atoll's hosted-island
 * descriptor shape is an atoll-shape cross-cutting concern,
 * not a pacific-atoll-specific setting. A second atoll
 * declares its own {@code atoll.islands:} list and inherits
 * the same {@code GET /api/atoll/remotes} endpoint via
 * auto-configuration.
 *
 * <h2>Why {@code atoll.islands:} prefix (not {@code archipelago.*})</h2>
 * The {@code archipelago.security.google.*} prefix
 * (see {@code core/spring/authentication/google/}) matches
 * the framework's security namespace. The atoll-shape
 * namespace is distinct from the auth namespace; this lib's
 * prefix is {@code atoll.islands:} so a consumer can
 * colocate {@code atoll.islands:} + {@code archipelago.security.*}
 * in the same {@code application.yml} without ambiguity.
 * Future atoll-shape libs (atoll-monitoring, atoll-feature-flags)
 * would use {@code atoll.monitoring:} / {@code atoll.features:}
 * under the same {@code atoll.*} root.
 *
 * <param islands The list of islands the atoll hosts. Never
 *                {@code null} after the compact-constructor default;
 *                an empty list renders an atoll menu with no
 *                remote links (the SPA's chrome handles the empty
 *                case gracefully).
 */
@ConfigurationProperties(prefix = "atoll")
record AtollRemotesProperties(
    List<IslandDescriptor> islands
) {

    /**
     * Compact constructor: coerces a {@code null} islands list to an
     * empty one so downstream code can call {@link List#isEmpty()}
     * without a null guard. A consumer that hasn't declared any
     * islands yet (a fresh scaffold) still passes a typed list to the
     * auto-configured controller.
     */
    public AtollRemotesProperties {
        islands = islands == null ? List.of() : List.copyOf(islands);
    }
}