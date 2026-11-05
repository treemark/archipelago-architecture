package com.archipelago.core.authentication.google;

import com.archipelago.core.authentication.exception.ConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Configuration for the Google authentication provider. Bound from
 * the {@code archipelago.security.google.*} property tree in the
 * consumer's {@code application.yml}.
 *
 * <h2>Properties</h2>
 * <ul>
 *   <li>{@code client-id} — the OAuth 2.0 client ID issued by
 *       Google Cloud Console. When set, the provider enforces
 *       token audience ({@code aud}) equality with this value.
 *       When unset, audience is NOT enforced (signature + issuer +
 *       expiry are still checked). Production deployments should
 *       always set this.</li>
 *   <li>{@code allowed-issuers} — list of accepted {@code iss}
 *       claim values. Default: both Google issuers
 *       ({@code accounts.google.com} and
 *       {@code https://accounts.google.com}). Override only if
 *       Google publishes a new issuer and you need to support
 *       tokens issued under the old one during a transition.</li>
 * </ul>
 *
 * <h2>Why aud-enforcement is opt-in</h2>
 * Per the framework's "framework, not application" rule (see
 * {@code documentation/architecture/fundamentals.md} §478–480),
 * the library is generic. A consumer running locally against a
 * mock IdP or against a non-Google OAuth provider may legitimately
 * not have a Google client ID yet. The default behavior (signature
 * + issuer + expiry verified, audience not enforced) is
 * defensible for development but MUST be tightened before
 * production.
 *
 * <p>Validated by
 * {@link #validate()} at startup; an invalid configuration throws
 * {@link ConfigurationException} so Spring Boot fails fast with a
 * clear message.
 *
 * @param clientId        The OAuth 2.0 client ID. May be {@code null}
 *                        in development; production deployments
 *                        should always set it.
 * @param allowedIssuers  The accepted {@code iss} values. Never
 *                        empty after validation.
 */
@ConfigurationProperties(prefix = "archipelago.security.google")
public record GoogleAuthenticationProperties(
    String clientId,
    List<String> allowedIssuers
) {

    /**
     * Default issuer list. Google publishes two equivalent forms;
     * we accept both. The order is load-bearing — the
     * {@link GoogleAuthenticationProvider} constructor pins
     * {@code .get(0)} into {@code TokenVerifier.Builder.setIssuer},
     * which accepts exactly one string, so the FIRST entry is
     * the verifier's expected issuer. The modern
     * HTTPS-prefixed form sits first because current Google ID
     * tokens carry {@code iss: "https://accounts.google.com"};
     * the non-{@code https://} form is retained as a manual
     * fallback re-checked after a successful signature
     * verification. Reordering without verifying the resulting
     * provider-side behavior is a regression risk;
     * see the comment at {@code GoogleAuthenticationProvider}'s
     * constructor and the integration-test ISSUER mirror at
     * {@code PacificAtollSecurityIT}.
     */
    public static final List<String> DEFAULT_ALLOWED_ISSUERS = List.of(
        "https://accounts.google.com",
        "accounts.google.com"
    );

    /**
     * Compact constructor: defaults {@code allowedIssuers} to the
     * framework-recognised Google issuer list when the consumer's
     * config omits the property.
     */
    public GoogleAuthenticationProperties {
        if (allowedIssuers == null || allowedIssuers.isEmpty()) {
            allowedIssuers = DEFAULT_ALLOWED_ISSUERS;
        } else {
            // Defensive copy so external mutation of the configured
            // list doesn't affect the runtime view.
            allowedIssuers = List.copyOf(allowedIssuers);
        }
    }

    /**
     * Validate the configuration. Called by
     * {@code GoogleAuthenticationProvider}'s constructor — a
     * misconfigured deployment fails at boot rather than at the
     * first request.
     *
     * @throws ConfigurationException if {@code allowedIssuers} is
     *                                empty after the default
     *                                resolution (defensive — should
     *                                never happen given the
     *                                compact-constructor logic).
     */
    public void validate() {
        if (allowedIssuers.isEmpty()) {
            throw new ConfigurationException(
                "archipelago.security.google.allowed-issuers must contain "
                    + "at least one issuer (default: "
                    + DEFAULT_ALLOWED_ISSUERS + ")");
        }
    }
}
