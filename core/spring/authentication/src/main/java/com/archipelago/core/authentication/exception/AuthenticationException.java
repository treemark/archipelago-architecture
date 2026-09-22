package com.archipelago.core.authentication.exception;

/**
 * Typed root exception for all authentication failures. The
 * framework's authentication library surfaces four typed
 * exceptions; catch this base type when you don't care about the
 * specific subtype, or catch one of the subtypes when you need to
 * map a specific failure mode to a specific HTTP status (e.g.
 * {@link TokenExpiredException} → {@code 401} with a "token
 * expired" message; {@link InvalidTokenException} → {@code 401}
 * with a generic "invalid token" message; {@link ConfigurationException}
 * → {@code 500} with a "misconfiguration" message and a server log
 * alert).
 *
 * <p>This exception is NOT a Spring exception — it deliberately
 * does not extend {@code org.springframework.security.core.AuthenticationException}
 * or {@code org.springframework.security.access.AccessDeniedException}.
 * The framework's {@code AuthenticationFilter} catches the typed
 * subtypes and converts them to the appropriate Spring Security
 * authentication-failure response (via the
 * {@code AuthenticationEntryPoint}), so the auth lib doesn't
 * leak its exception types into consumer code.
 *
 * <p>Mirrors {@code FormValidationException} from
 * {@code core/spring/form}: a typed root with a few concrete
 * subtypes, caught by a single handler that maps them to a
 * uniform wire envelope.
 */
public class AuthenticationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public AuthenticationException(String message) {
        super(message);
    }

    public AuthenticationException(String message, Throwable cause) {
        super(message, cause);
    }
}
