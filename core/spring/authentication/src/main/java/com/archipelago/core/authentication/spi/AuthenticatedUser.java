package com.archipelago.core.authentication.spi;

import java.util.Collections;
import java.util.Map;

/**
 * The framework's principal abstraction. Every authentication
 * provider — Google today, future Microsoft / Auth0 / Cognito
 * siblings — maps its native token claims to an
 * {@code AuthenticatedUser} so downstream code (Spring Security
 * filters, controllers, the {@link RoleResolver}) works against a
 * single typed contract instead of provider-specific shapes.
 *
 * <p>The record is deliberately exhaustive about the claims
 * every IdP surfaces today (id, provider, email, email-verified
 * flag, display name, picture URL) plus a {@link #attributes()}
 * escape hatch for provider-specific extensions. Strong-typing the
 * common fields keeps call sites readable (no
 * {@code user.attributes().get("email")}); the escape hatch keeps
 * the framework generic when an IdP adds a new claim that the
 * framework hasn't modeled yet.
 *
 * <p>Per the framework's strong-typing value (see
 * {@code documentation/architecture/fundamentals.md} §"Strong
 * typing over weak typing"), prefer the typed accessors over
 * {@link #attributes()} whenever the field is known. The
 * {@link #attributes()} map is for genuinely provider-specific
 * extensions (e.g. Google Workspace group membership, Auth0
 * custom claims).
 *
 * <p>The {@link #provider()} field is the framework's stable
 * identifier for the IdP that issued the token. Today this is
 * always {@code "google"} from the
 * {@code core/spring/authentication/google} module; future
 * sibling modules will return {@code "microsoft"}, {@code "auth0"},
 * etc. Consumers that need provider-specific behavior should
 * {@code switch} on this value rather than {@code instanceof}-check
 * a concrete provider class — the latter couples to the SPI's
 * implementation and breaks the moment a second provider lands.
 *
 * @param id           Stable, opaque user identifier (Google's
 *                     {@code sub} claim, Auth0's {@code sub}, etc.).
 *                     Use this as the foreign key in the future
 *                     RBAC module's role-assignment tables.
 * @param provider     The IdP that issued this user. Stable string
 *                     — see the Javadoc above.
 * @param email        The user's primary email address, or
 *                     {@code null} if the IdP did not surface one.
 * @param emailVerified Whether the IdP has verified this email.
 *                     Consumers that gate sensitive operations on
 *                     verified-email-only flows should check this.
 *                     {@code null} means "IdP did not assert", which
 *                     is weaker than {@code false}.
 * @param displayName  The user's display name, or {@code null}.
 * @param pictureUrl   URL to the user's avatar image, or
 *                     {@code null}. No validation is performed on
 *                     this URL — it's the SPA's responsibility to
 *                     sanitize before rendering.
 * @param attributes   Provider-specific extension claims. The
 *                     framework reads {@code null} as an empty map,
 *                     never as "missing"; consumers can rely on
 *                     {@link Map#isEmpty()} instead of null checks.
 */
public record AuthenticatedUser(
    String id,
    String provider,
    String email,
    Boolean emailVerified,
    String displayName,
    String pictureUrl,
    Map<String, Object> attributes
) {
    /**
     * Compact constructor: coerces a {@code null} attributes map to
     * an empty one so downstream code can call {@link Map#isEmpty()}
     * without a null guard. IdP implementations that have no
     * extension claims still pass a typed {@link AuthenticatedUser}.
     */
    public AuthenticatedUser {
        attributes = attributes == null
            ? Collections.emptyMap()
            : Map.copyOf(attributes);
    }
}
