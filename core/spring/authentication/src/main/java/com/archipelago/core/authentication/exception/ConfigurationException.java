package com.archipelago.core.authentication.exception;

/**
 * Thrown at startup when the framework's authentication
 * configuration is missing or invalid — e.g.
 * {@code archipelago.security.google.client-id} not set when
 * {@code aud}-enforcement is required, or the
 * {@code allowedIssuers} list is empty. Surfaced as a
 * {@link RuntimeException} from the auto-configuration so Spring
 * Boot fails fast with a clear message rather than silently
 * degrading to an insecure default.
 *
 * <p>Distinct from {@link InvalidTokenException} and
 * {@link TokenExpiredException} because those are runtime /
 * per-request failures; {@code ConfigurationException} is a
 * deployment-time bug that should crash the boot and page the
 * operator.
 */
public class ConfigurationException extends AuthenticationException {

    private static final long serialVersionUID = 1L;

    public ConfigurationException(String message) {
        super(message);
    }
}
