package com.archipelago.core.authentication.spi;

import com.archipelago.core.authentication.exception.AuthenticationException;

/**
 * The provider seam. Every authentication provider — Google today,
 * future Microsoft / Auth0 / Cognito siblings — implements this
 * interface and ships its own auto-configuration that registers the
 * implementation as a Spring bean. The framework's
 * {@code AuthenticationFilter} delegates to the registered provider
 * to validate incoming Bearer tokens, so a consumer can switch
 * providers by swapping the dependency on their classpath (no
 * consumer-side code change required).
 *
 * <p>This interface is the canonical example of the framework's
 * "decoupled code over coupled code" value (see
 * {@code documentation/architecture/fundamentals.md} §"Decoupled
 * code over coupled code"): the framework prefers to depend on the
 * abstraction rather than the concrete, because the alternative
 * implementation (a future sibling module) is real and on the
 * roadmap.
 *
 * <h2>Contract</h2>
 * <ul>
 *   <li>{@link #supports(String)} — a cheap format-only check
 *       (header shape, length, prefix). Implementations should
 *       NOT perform cryptographic verification in this method —
 *       the filter chain uses it as a fast-path to pick which
 *       provider to delegate to when more than one is on the
 *       classpath. Returning {@code true} means "this token
 *       looks like it could be mine; call {@code verify}"; a
 *       cryptographic failure in {@code verify} will throw
 *       {@link com.archipelago.core.authentication.exception.InvalidTokenException}.</li>
 *   <li>{@link #verify(String)} — full verification. Returns the
 *       mapped {@link AuthenticatedUser} on success. Throws one
 *       of the typed exceptions in
 *       {@code com.archipelago.core.authentication.exception.*}
 *       on failure; never returns {@code null}.</li>
 * </ul>
 *
 * <h2>Thread safety</h2>
 * Implementations must be thread-safe — the framework's
 * {@code AuthenticationFilter} is invoked concurrently from
 * multiple request threads. The provided
 * {@code GoogleAuthenticationProvider} is stateless (its
 * underlying {@code GoogleIdTokenVerifier} is documented
 * thread-safe by the Google Auth library team).
 */
public interface AuthenticationProvider {

    /**
     * The stable IdP identifier this provider issues for its
     * {@link AuthenticatedUser#provider()} field. Used by the
     * framework's logging + observability wiring to attribute
     * a request to a specific provider when more than one is
     * on the classpath.
     *
     * <p>Today: {@code "google"} from this module's
     * implementation. Future siblings: {@code "microsoft"},
     * {@code "auth0"}, etc. The string is part of the framework
     * contract — consumers may switch on it.
     */
    String providerId();

    /**
     * Cheap format-only check. Implementations should inspect the
     * token's header / length / prefix without performing any
     * cryptographic operation. Used by the filter chain as a
     * fast-path to delegate to the right provider when more than
     * one is on the classpath; if exactly one provider is
     * registered, the filter calls {@code verify} directly.
     *
     * @param token The raw Bearer token from the
     *              {@code Authorization} header (already stripped
     *              of the {@code "Bearer "} prefix by the filter).
     * @return {@code true} if this provider might be able to
     *         verify the token (caller should call {@code verify}
     *         next), {@code false} if the token's shape makes it
     *         clearly impossible (e.g. wrong length, wrong
     *         structure for a JWT, missing required claims).
     */
    boolean supports(String token);

    /**
     * Full cryptographic verification of the token. On success,
     * returns a fully-populated {@link AuthenticatedUser}. On
     * failure, throws a typed exception from
     * {@code com.archipelago.core.authentication.exception.*}.
     *
     * <p>Implementations must validate at minimum: signature,
     * {@code exp}, and {@code iss} (where applicable). Optional:
     * {@code aud} (only enforced when the consumer's config
     * specifies a client ID). Token revocation is OUT of scope
     * for this method — Google ID tokens are short-lived and
     * revocation is the SPA's responsibility.
     *
     * @param token The raw Bearer token (already stripped of
     *              the {@code "Bearer "} prefix).
     * @return The mapped principal. Never {@code null}.
     * @throws AuthenticationException On any verification failure.
     *         Callers should not catch subtypes individually —
     *         catch {@link AuthenticationException} and map the
     *         subtypes to HTTP statuses via a custom
     *         {@code @RestControllerAdvice} if needed.
     */
    AuthenticatedUser verify(String token) throws AuthenticationException;
}
