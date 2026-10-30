package com.archipelago.core.atoll.config;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The framework's atoll-shape SPA-side chrome configuration
 * endpoint: {@code GET /api/atoll/config} returns the
 * atoll's public-by-design chrome configuration so the SPA can
 * mount the framework's Google auth entry point without
 * having to compile a client id into its TypeScript.
 *
 * <p>The endpoint binds {@code archipelago.security.google.client-id}
 * from the consumer's {@code application.yml} (the same
 * property {@code :core:spring:authentication:google}'s
 * {@code GoogleAuthenticationProperties} binds on the
 * BFF-side). Avoiding a direct cross-lib dependency on
 * {@code :google} keeps {@code core/spring/atoll} agnostic of
 * which auth provider (Google, Microsoft, Auth0, etc.) the
 * consumer has wired — the property name happens to be
 * google-flavoured today because the framework's first
 * provider sibling is Google; a future session could
 * generalise the response shape to a {@code List<ProviderConfig>}.
 *
 * <h2>Why this lives in {@code core/spring/atoll} (not the auth lib)</h2>
 * The endpoint serves the atoll's chrome (the
 * {@code <GoogleAuthProvider>} entry point's
 * {@code clientId} prop); the auth lib's
 * {@code /api/auth/me} is the BFF-authoritative view of an
 * already-authenticated principal. Two different concerns:
 * "what config does the SPA need to start" vs "who is the
 * caller". They share the same property namespace because
 * the auth-provider choice is one decision; the atoll-shape
 * lib is the natural seam where chrome configuration
 * crosses the BFF-SPA boundary.
 *
 * <h2>Unauthenticated by design</h2>
 * The SPA must be able to read {@code clientId} BEFORE a
 * Google sign-in round-trip completes (the
 * {@code <GoogleAuthProvider>} needs the {@code clientId} as
 * a mount-time prop). The consumer's {@code SecurityFilterChain}
 * allowlists {@code /api/atoll/config} alongside
 * {@code /actuator/health} (load-balancer probes) — both
 * are intentionally pre-auth. The {@code clientId} is
 * public-by-design (SAML/OIDC client ids are routinely
 * shipped in browser code; only client SECRETS are
 * sensitive). The BFF never binds the {@code client_secret}
 * to anything reachable pre-auth (and the framework's
 * {@code :google} provider does not bind a secret at all
 * for the {@code flow: 'implicit'} SPA path).
 *
 * <p>The endpoint is auto-configured by
 * {@link AtollConfigAutoConfiguration}; a consumer that
 * wants a different URL surface (e.g. prefix-mounted at
 * {@code /shell/config}) registers a subclass bean.
 */
@RestController
@RequestMapping("/api/atoll")
@Tag(name = "atoll-config", description = "Atoll shell chrome configuration (SPA reads to mount auth / framework integrations)")
public class AtollConfigController {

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

    public AtollConfigController(
        @Value("${archipelago.security.google.client-id:}") String googleClientId
    ) {
        this.googleClientId = googleClientId;
    }

    /**
     * The atoll's chrome configuration. Returns the bound
     * record verbatim; {@code googleClientId} is {@code null}
     * when the consumer has not yet wired
     * {@code archipelago.security.google.client-id}. SPA
     * consumer behaviour on {@code null}: the master-plan
     * Session E wires pac-atoll's {@code <GoogleAuthProvider>}
     * mount to short-circuit when the resolution yields null
     * (renders an "auth not configured" hint instead of
     * crashing trying to initialise GIS with no client).
     */
    @GetMapping("/config")
    public AtollConfigResponse config() {
        return new AtollConfigResponse(googleClientId);
    }
}
