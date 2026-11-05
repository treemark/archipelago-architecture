package com.archipelago.core.authentication.google.config;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The framework's google-auth-shape SPA-side chrome configuration
 * endpoint: {@code GET /api/auth/google/config} returns the
 * Google OAuth client id (and future per-provider config) so
 * the SPA can mount the framework's Google auth entry point
 * without compiling a client id into its TypeScript.
 *
 * <p>The endpoint binds
 * {@code archipelago.security.google.client-id} from the
 * consumer's {@code application.yml} (the same property
 * {@code GoogleAuthenticationProperties} binds on the
 * BFF-side). Living in {@code :core:spring:authentication:google}
 * (not the atoll library) keeps the dependency direction
 * one-way: every consumer of {@code :google} (atolls, islands,
 * provider-agnostic tooling) gets {@code /api/auth/google/config}
 * automatically, while consumers of {@code :atoll} alone do
 * not need to depend on the auth lib for chrome config.
 *
 * <h2>Why this lives in {@code :google} (not the SPI aggregator)</h2>
 * The endpoint serves google-specific chrome config. A
 * hypothetical {@code :core:spring:authentication:microsoft}
 * sibling would publish its own
 * {@code /api/auth/microsoft/config} symmetrically; the
 * framework's authentication SPI aggregator
 * ({@code :core:spring:authentication}'s {@code MeController}
 * at {@code /api/auth/me}) is the provider-agnostic half.
 * The two concerns live apart because the SPI never knows
 * which provider is in use; the chrome config is
 * provider-specific by design. Moving this controller out
 * of {@code :atoll} (where Session E originally placed it
 * because atoll was the first wired consumer) aligns the
 * module with provider-isolation.
 *
 * <h2>Unauthenticated by design</h2>
 * The SPA must be able to read {@code clientId} BEFORE a
 * Google sign-in round-trip completes (the
 * {@code <GoogleAuthProvider>} needs the {@code clientId} as
 * a mount-time prop). The consumer's {@code SecurityFilterChain}
 * allowlists {@code /api/auth/google/config} alongside
 * {@code /actuator/health} (load-balancer probes) — both are
 * intentionally pre-auth. The {@code clientId} is
 * public-by-design (SAML/OIDC client ids are routinely
 * shipped in browser code; only client SECRETS are
 * sensitive). The BFF never binds the {@code client_secret}
 * to anything reachable pre-auth (and the framework's
 * {@code :google} provider does not bind a secret at all
 * for the {@code flow: 'implicit'} SPA path).
 *
 * <p>The endpoint is auto-configured by
 * {@link GoogleAuthenticationConfigurationAutoConfiguration};
 * a consumer that wants a different URL surface (e.g.
 * prefix-mounted at {@code /auth/google/config}) registers a
 * subclass bean.
 */
@RestController
@RequestMapping("/api/auth/google")
@Tag(name = "google-auth-config", description = "Google authentication configuration (SPA reads to mount auth chrome)")
public class GoogleAuthenticationConfigurationController {

    /**
     * The bound OAuth client id. Read with a {@code ""}
     * default so the endpoint never fails: a fresh scaffold
     * that has not yet wired the property returns
     * {@code googleClientId: null} in JSON (the record's
     * compact constructor coerces empty to null). When the
     * property IS bound the literal string value flows
     * through verbatim.
     *
     * <p>Why {@code ""} (empty string) instead of
     * {@code null} as the Spring default: Spring's
     * {@code @Value} cannot bind to a primitive {@code null}
     * without a custom binder; the empty string default
     * preserves the type-resolution contract and is
     * normalised to {@code null} at the record layer.
     */
    private final String googleClientId;

    public GoogleAuthenticationConfigurationController(
        @Value("${archipelago.security.google.client-id:}") String googleClientId
    ) {
        this.googleClientId = googleClientId;
    }

    /**
     * The Google authentication configuration. Returns the
     * bound record verbatim; {@code googleClientId} is
     * {@code null} when the consumer has not yet wired
     * {@code archipelago.security.google.client-id}. SPA
     * consumer behaviour on {@code null}: the framework's
     * {@code <GoogleAuthProvider>} mount short-circuits
     * when the resolution yields null (renders an
     * "auth not configured" hint instead of crashing trying
     * to initialise GIS with no client).
     */
    @GetMapping("/config")
    public GoogleAuthenticationConfigurationResponse config() {
        return new GoogleAuthenticationConfigurationResponse(googleClientId);
    }
}