package com.archipelago.core.authentication.security;

import com.archipelago.core.authentication.spi.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The framework's "who am I" endpoint. {@code GET /api/auth/me}
 * returns the verified principal — drawn from the framework's
 * {@link AuthPrincipalAuthentication} populated by
 * {@link AuthenticationFilter} after a successful
 * {@link com.archipelago.core.authentication.spi.AuthenticationProvider#verify}
 * — as the SPA-facing {@link MeResponse} DTO.
 *
 * <p>The endpoint is provider-agnostic identity surface: no
 * IdP-specific verification logic, no role / permission
 * machinery. The framework's horizontal-vs-vertical rule (see
 * {@code documentation/architecture/fundamentals.md} Glossary
 * "Horizontal concern") puts this concern at the aggregator
 * level. The auth filter runs before this controller on every
 * request; when the filter verifies a Bearer, this controller
 * sees an {@link AuthPrincipalAuthentication}; when the request
 * is anonymous, Spring Security's
 * {@code ExceptionTranslationFilter} routes to the framework's
 * {@link AuthenticationEntryPoint} for a uniform {@code 401}
 * before the controller runs (the defensive branch below is a
 * belt-and-braces for custom filter configurations).
 *
 * <p>{@link Tag} annotations are how the framework's static
 * OpenAPI generator groups paths in the emitted spec. The
 * {@code @Tag("auth")} grouping here + {@code @Operation}
 * summary ensures the consumer's generated client types the
 * response under the auth tag (RFC #4 in
 * {@code dev-log/authentication/authentication-atoll-integration-plan.md}
 * §"Risks and open questions").
 */
@RestController
@RequestMapping("/api/auth")
@Tag(
    name = "auth",
    description = "Authentication endpoints (provider-agnostic identity surface)"
)
public class MeController {

    /**
     * The verified principal. Reads
     * {@code SecurityContextHolder} directly — the framework's
     * strong-typing value prefers explicit typed lookups over
     * annotation-driven magic.
     */
    @GetMapping("/me")
    @Operation(
        summary = "Returns the verified principal",
        description = "Reads SecurityContextHolder populated by " +
            "AuthenticationFilter after a successful Provider.verify. " +
            "Returns 401 when the caller is anonymous (no Bearer)."
    )
    public ResponseEntity<MeResponse> me() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
            || !authentication.isAuthenticated()
            || !(authentication.getPrincipal() instanceof AuthenticatedUser user)
            || authentication instanceof org.springframework.security.authentication.AnonymousAuthenticationToken) {
            // Anonymous: 401 with the framework's uniform envelope.
            // Spring Security's ExceptionTranslationFilter usually
            // routes the 401 before this controller runs; the
            // defensive branch keeps the contract honest in custom
            // SecurityFilterChain configurations.
            return ResponseEntity.status(401).build();
        }
        return ResponseEntity.ok(MeResponse.from(user));
    }
}