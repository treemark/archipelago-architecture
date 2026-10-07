package com.archipelago.core.authentication.exception;

/**
 * Thrown when a token fails cryptographic verification or
 * format/audience validation: bad signature, malformed JWT, wrong
 * audience (when {@code aud} is enforced), missing required
 * claims, etc.
 *
 * <p>The framework's {@code AuthenticationFilter} catches this
 * and routes the request to the {@code AuthenticationEntryPoint}
 * which returns a uniform {@code 401 + {error: "unauthenticated",
 * message: "..."}} envelope.
 *
 * <p>The exception message is intentionally generic in production
 * logs (to avoid leaking which specific claim failed to potential
 * attackers); detailed reasons are written to the server log but
 * not surfaced in the response body. A consumer can override the
 * message by setting
 * {@code archipelago.security.google.error-message} (not yet
 * implemented — see the future-session list in
 * {@code dev-log/authentication/authentication-foundation-plan.md}).
 */
public class InvalidTokenException extends AuthenticationException {

    private static final long serialVersionUID = 1L;

    public InvalidTokenException(String message) {
        super(message);
    }

    public InvalidTokenException(String message, Throwable cause) {
        super(message, cause);
    }
}
