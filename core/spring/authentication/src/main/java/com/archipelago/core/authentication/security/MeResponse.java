package com.archipelago.core.authentication.security;

import com.archipelago.core.authentication.spi.AuthenticatedUser;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * The framework's "me" response DTO. Returned verbatim by
 * {@code GET /api/auth/me} so the SPA's chrome (atoll menu bar's
 * {@code <MePanel>} or a consumer-rendered equivalent) can render
 * the verified user's identity without making a second
 * page-specific round-trip.
 *
 * <h2>Identity, not authorization</h2>
 * This DTO carries identity only: the typed claim accessor surface
 * of the JVM {@link AuthenticatedUser} record, mirroring the
 * React-typed {@code AuthenticatedUser} interface in
 * {@code core/react/authentication/src/types.ts} and the
 * {@code toAuthenticatedUser} function in
 * {@code core/react/authentication/google/src/google-jwt.ts}.
 *
 * <p>No roles, no permissions, no authority collection. The
 * framework's authentication-!= authorization split (see
 * {@code documentation/architecture/fundamentals.md} §"Framework
 * values") puts those concerns in a future
 * {@code :core:spring:authentication:rbac} module.
 *
 * <h2>Cross-tier JSON contract preservation</h2>
 * Field names match the React-typed {@code AuthenticatedUser}
 * ({@code id}, {@code provider}, {@code email},
 * {@code emailVerified}, {@code displayName}, {@code pictureUrl},
 * {@code attributes}). A SPA reading {@code GET /api/auth/me}'s
 * payload sees the same keyed object it would see if it derived
 * an {@code AuthenticatedUser} client-side from a decoded JWT.
 *
 * <h2>Optional field semantics</h2>
 * {@link JsonInclude.Include#NON_NULL} on the record suppresses
 * null fields: a token that didn't surface {@code email} emits
 * {@code {"id":"...","provider":"google"}} with no
 * {@code "email":null} noise. SPA can rely on
 * {@code if ("email" in user)}.
 *
 * <p>{@link #emailVerified()} is {@code Boolean} (boxed) because
 * the IdP's claim is tri-state: {@code true}, {@code false}, or
 * absent. {@code null} = "IdP did not assert", weaker than an
 * explicit {@code false}; the typed {@code Boolean} preserves the
 * distinction over the wire.
 *
 * @param id            Stable subject identifier ({@code sub}).
 *                      Always non-null per
 *                      {@link AuthenticatedUser#id()}.
 * @param provider      IdP that issued the token. Stable
 *                      string; matches
 *                      {@code AuthenticationProvider.providerId()}.
 * @param email         Primary email, or {@code null}.
 * @param emailVerified Tri-state IdP assertion (see class
 *                      Javadoc).
 * @param displayName   User's display name, or {@code null}.
 * @param pictureUrl    URL to the user's avatar, or {@code null}.
 *                      No URL validation; SPA must sanitize.
 * @param attributes    Provider-specific extension claims
 *                      (already filtered to non-well-known claims
 *                      by the provider sibling). Omitted from
 *                      JSON when empty.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MeResponse(
    String id,
    String provider,
    String email,
    Boolean emailVerified,
    String displayName,
    String pictureUrl,
    Map<String, Object> attributes
) {

    /**
     * Map the JVM's {@link AuthenticatedUser} principal to the
     * SPA-facing DTO. Pure: same input → same output. No field
     * renaming, no camelCase conversion, no claim re-mapping —
     * the cross-tier JSON contract depends on direct pass-through.
     *
     * <p>Empty {@link AuthenticatedUser#attributes()} is coerced
     * to {@code null} so {@code @JsonInclude(NON_NULL)} omits the
     * field; consumers that have no extension claims produce a
     * clean response without a trailing {@code "attributes":{}}.
     */
    public static MeResponse from(AuthenticatedUser user) {
        return new MeResponse(
            user.id(),
            user.provider(),
            user.email(),
            user.emailVerified(),
            user.displayName(),
            user.pictureUrl(),
            user.attributes().isEmpty() ? null : user.attributes()
        );
    }
}