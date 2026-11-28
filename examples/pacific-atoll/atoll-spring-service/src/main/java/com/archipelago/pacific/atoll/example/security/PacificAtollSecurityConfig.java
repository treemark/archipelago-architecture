package com.archipelago.pacific.atoll.example.security;

import com.archipelago.core.authentication.security.AuthenticationEntryPoint;
import com.archipelago.core.authentication.security.AuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Pacific-atoll BFF's {@code SecurityFilterChain}. Wires the
 * framework's {@link AuthenticationFilter} ahead of Spring
 * Security's default {@link UsernamePasswordAuthenticationFilter}
 * so Bearer validation runs before the basic-auth chain.
 *
 * <h2>Stateless</h2>
 * {@code csrf().disable()} + {@code sessionManagement(STATELESS)}.
 * The framework's stance on "JWT forwarded by the shell" (see
 * {@code dev-log/atoll/atoll-open-questions.md} §4) requires
 * stateless BFFs; the framework's filter already does not maintain
 * a session (it clears the
 * {@link org.springframework.security.core.context.SecurityContextHolder}
 * on its way out per the filter's documented contract), but we
 * remove the session surface at the Spring Security chain layer
 * too so a future operator can rely on the absence of a session
 * store rather than the absence of session-cookie reads here.
 *
 * <h2>Route shape (atoll-specific)</h2>
 * Differs from seashell-island's narrower allowlist: pac-atoll
 * already has live endpoints (Session 4's
 * {@code /api/atoll/remotes} from {@code :core:spring:atoll}; the
 * framework's {@code /api/auth/me} from {@code :core:spring:authentication}).
 * <ul>
 *   <li>{@code /actuator/health}, {@code /v3/api-docs/**},
 *       {@code /swagger-ui/**}, {@code /swagger-ui.html} —
 *       {@code permitAll()} (load balancer probes + developer-
 *       facing spec page).</li>
 *   <li>{@code /api/auth/google/config} — {@code permitAll()}.
 *       The SPA reads this BEFORE any auth state exists so
 *       its {@code <GoogleAuthProvider>} entry point can
 *       mount with the {@code clientId} the BFF has bound
 *       from {@code archipelago.security.google.client-id}.
 *       The client id is public-by-design on OAuth client ids
 *       for the {@code flow: 'implicit'} SPA path; secrets
 *       are never bound to this endpoint. The endpoint was
 *       added in Session E at {@code GET /api/atoll/config}
 *       (under {@code :core:spring:atoll}); Session I migrated
 *       it to {@code GET /api/auth/google/config} (under
 *       {@code :core:spring:authentication:google}) for
 *       provider-isolation. See
 *       {@code dev-log/authentication/atoll-integration-session-I-google-auth-config-refactor.md}.</li>
 *   <li>{@code /api/atoll/remotes} — {@code permitAll()}.
 *       The SPA's chrome (the framework's {@code <AtollMenu>} +
 *       {@code <AtollIslandsRouter>} + the atoll's own
 *       {@code <BearerForwarder>}) consumes the manifest via
 *       {@code useIslands()} BEFORE any auth state exists; if
 *       this route were auth-gated the SPA could not paint the
 *       menu, build the route table, or auto-derive the
 *       Bearer-forwarder allow-list. The manifest payload
 *       (id / baseUrl / label / pathPrefix) carries no
 *       caller-scoped data, so making it publicly readable has
 *       no privacy cost. The bearer filter still runs ahead of
 *       authorization (see {@link AuthenticationFilter} +
 *       {@code AuthenticationEntryPoint}); a malformed or
 *       non-trusted Bearer is rejected with a 401 envelope
 *       regardless of the route's {@code permitAll()}
 *       status — the {@code permitAll()} posture covers only
 *       "no token presented". See Session F Phase 2
 *       dev-log/authentication/atoll-integration-step2-401-fix.md.</li>
 *   <li>{@code /api/auth/**} — {@code authenticated()}. The
 *       framework's {@code MeController} runs here; without
 *       authentication enabled, the
 *       {@link AuthenticationEntryPoint}'s 401 envelope would
 *       be routed to itself.</li>
 *   <li>{@code anyRequest()} — {@code authenticated()}. The
 *       framework's "decoupled code over coupled code" value
 *       names the security boundary an opt-in concern; this is
 *       the atoll's expression of that opt-in. **Deliberately
 *       NOT {@code denyAll()}** — pac-atoll has live endpoints
 *       and the Session-4 contract for {@code /api/atoll/remotes}
 *       depends on the deny-by-default / permit-by-explicit-rule
 *       shape being a default-deny not a default-allow.</li>
 * </ul>
 *
 * <h2>Override points (consumer extension)</h2>
 * <ul>
 *   <li>{@code AuthenticationFilter} / {@code AuthenticationEntryPoint}
 *       can be replaced: declare your own
 *       {@code @Bean(@ConditionalOnMissingBean(...))} for either
 *       type; the framework's auto-configured beans (§"ConditionalOnMissingBean
 *       guard" in
 *       {@code core/spring/authentication/.../AuthenticationAutoConfiguration.java})
 *       yield to the consumer.</li>
 *   <li>{@code AuthenticationProvider} can be replaced: declare
 *       a {@code @Bean(@ConditionalOnMissingBean(AuthenticationProvider.class))}
 *       of your own; the {@code :google} provider's auto-configured
 *       bean yields. The IT
 *       {@code PacificAtollSecurityIT.MockAuthorizationServerConfig}
 *       uses this seam to inject a test provider with the
 *       {@code com.google.auth.oauth2.TokenVerifier.Builder#setPublicKey(PublicKey)}
 *       (1.39.0) verification seam pointed at a test RSA keypair.</li>
 *   <li>The whole chain can be replaced with another
 *       {@code @Bean SecurityFilterChain} — Spring Security
 *       supports multiple chains with different matchers, but
 *       pac-atoll declares a single canonical chain.</li>
 * </ul>
 *
 * <p>Session D of
 * {@code dev-log/authentication/authentication-atoll-integration-plan.md}.
 */
@Configuration
public class PacificAtollSecurityConfig {

    @Bean
    public SecurityFilterChain pacificAtollSecurityFilterChain(
            HttpSecurity http,
            AuthenticationFilter authenticationFilter,
            AuthenticationEntryPoint authenticationEntryPoint
    ) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(
                authenticationFilter,
                UsernamePasswordAuthenticationFilter.class)
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(authenticationEntryPoint))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/actuator/health",
                    "/v3/api-docs/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html",
                    // Session E/I: pac-atoll SPA reads
                    // /api/auth/google/config on boot to resolve
                    // the googleClientId before the
                    // <GoogleAuthProvider> mounts. Public-by-design
                    // (OAuth client ids are routinely shipped to
                    // the browser; only client secrets are
                    // sensitive). The BFF never binds
                    // google_client_secret to this path.
                    // Path: Session E put the endpoint at
                    // /api/atoll/config (under
                    // :core:spring:atoll); Session I moved it to
                    // /api/auth/google/config (under
                    // :core:spring:authentication:google).
                    "/api/auth/google/config",
                    // By the same logic the SPA's chrome (AtollMenu +
                    // AtollIslandsRouter + BearerForwarder) reads
                    // /api/atoll/remotes BEFORE any auth state
                    // exists; the manifest payload carries no
                    // caller data, so permitAll is the correct
                    // posture. See the matching <li> bullet above.
                    "/api/atoll/remotes",
                    // /error — Tomcat's ERROR dispatcher strips
                    // the Authorization header (Servlet spec);
                    // the security chain's re-run hits
                    // AuthorizationFilter with an empty
                    // SecurityContextHolder ⇒ deny at line 98
                    // without this permit. Symptom: 500→403
                    // in the live walkthrough 2026-11-06.
                    // Aligned with the framework's deny-by-
                    // default / permit-by-explicit-rule posture
                    // (Route shape bullet above). Symmetric
                    // with SeashellSecurityConfig per the
                    // mirror rule.
                    "/error"
                ).permitAll()
                .requestMatchers("/api/auth/**").authenticated()
                .anyRequest().authenticated());
        return http.build();
    }
}
