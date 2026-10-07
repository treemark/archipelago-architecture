package com.archipelago.core.authentication.exception;

/**
 * Thrown when a token's {@code exp} claim is in the past (allowing
 * for the small clock-skew tolerance the underlying
 * {@code GoogleIdTokenVerifier} applies by default). Distinct from
 * {@link InvalidTokenException} so the SPA can distinguish
 * "your token expired, refresh it" from "your token is malformed,
 * re-authenticate from scratch" — both map to {@code 401}, but the
 * client-side handling differs.
 *
 * <p>The framework's {@code AuthenticationFilter} catches this and
 * routes to the {@code AuthenticationEntryPoint}, which can include
 * an {@code error=token_expired} hint in the response body so the
 * SPA knows to attempt a silent refresh before prompting the user.
 */
public class TokenExpiredException extends AuthenticationException {

    private static final long serialVersionUID = 1L;

    public TokenExpiredException(String message) {
        super(message);
    }

    public TokenExpiredException(String message, Throwable cause) {
        super(message, cause);
    }
}
