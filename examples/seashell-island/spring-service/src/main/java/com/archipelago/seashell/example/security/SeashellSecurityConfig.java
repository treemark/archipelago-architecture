package com.archipelago.seashell.example.security;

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
 * Seashell BFF's {@code SecurityFilterChain}. Session G Act 1 —
 * near-clone of {@code PacificAtollSecurityConfig} (Session D) on the
 * seashell side. See
 * {@code dev-log/authentication/atoll-integration-session-g-act1-...md}.
 *
 * <h2>Stateless</h2>
 * {@code csrf().disable()} + {@code sessionManagement(STATELESS)} —
 * mirror rationale as pac-atoll: the framework's {@code AuthenticationFilter}
 * does not maintain a session (it clears
 * {@link org.springframework.security.core.context.SecurityContextHolder}
 * on its way out per the filter's documented contract), and we strip
 * the session surface at the Spring Security chain layer too so a
 * future operator can rely on the absence of a session store.
 *
 * <h2>Route shape (seashell-specific)</h2>
 * <ul>
 *   <li>{@code /actuator/health}, {@code /v3/api-docs/**},
 *       {@code /swagger-ui/**}, {@code /swagger-ui.html} —
 *       {@code permitAll()} (load balancer probes + developer-facing
 *       spec page).</li>
 *   <li>{@code /api/auth/google/config} — {@code permitAll()}.
 *       The standalone SPA reads this on boot to resolve
 *       {@code googleClientId} before the
 *       {@code <GoogleAuthProvider>} entry point mounts, in
 *       parallel with pac-atoll's pre-auth read. The endpoint
 *       is provided by {@code :core:spring:authentication:google}
 *       (Session I migration of Session E's
 *       {@code GET /api/atoll/config}; seashell has no SPA-side
 *       baked-constant copy of the client id — see
 *       {@code dev-log/authentication/atoll-integration-session-g-act1-...md}
 *       for the pre-I design and the Session I supersession).
 *       Client id is public-by-design; no secret is bound to
 *       this path.</li>
 *   <li>{@code /api/auth/**} + every other {@code /api/**} path —
 *       {@code authenticated()}. Seashell has no SPA cold-load
 *       manifest equivalent to pac-atoll's
 *       {@code /api/atoll/remotes} (seashell is a leaf island,
 *       not a host atoll); only the auth-config endpoint broadens
 *       the pre-auth allow-list.</li>
 *   <li>Default {@code anyRequest().authenticated()} so the chain
 *       shape is explicit-not-default (the framework's
 *       deny-by-default / permit-by-explicit-rule posture from
 *       pac-atoll's config applies verbatim).</li>
 * </ul>
 *
 * <h2>Override points</h2>
 * Mirrors pac-atoll's {@code AuthenticationFilter} /
 * {@code AuthenticationEntryPoint} /
 * {@code AuthenticationProvider}
 * {@code @ConditionalOnMissingBean} seams, so a future caller can
 * replace any single component without re-writing the chain.
 */
@Configuration
public class SeashellSecurityConfig {

    @Bean
    public SecurityFilterChain seashellSecurityFilterChain(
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
                    // Session I: seashell SPA reads
                    // /api/auth/google/config on boot to resolve
                    // googleClientId before mounting
                    // <GoogleAuthProvider>. Same pre-auth
                    // rationale as pac-atoll's allow-list entry
                    // for the same endpoint (the BFF configures
                    // the whole chrome; client id is
                    // public-by-design, no secret is bound).
                    "/api/auth/google/config",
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
                    // with PacificAtollSecurityConfig per the
                    // mirror rule.
                    "/error"
                ).permitAll()
                .requestMatchers("/api/auth/**").authenticated()
                .anyRequest().authenticated());
        return http.build();
    }
}
