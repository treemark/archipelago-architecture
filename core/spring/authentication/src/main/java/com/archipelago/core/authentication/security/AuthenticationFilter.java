package com.archipelago.core.authentication.security;

import com.archipelago.core.authentication.exception.AuthenticationException;
import com.archipelago.core.authentication.spi.AuthenticatedUser;
import com.archipelago.core.authentication.spi.AuthenticationProvider;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * The framework's servlet filter. Reads {@code Authorization:
 * Bearer <token>} from each incoming request, delegates to the
 * registered {@link AuthenticationProvider} to verify the token,
 * and populates the {@link SecurityContextHolder} with an
 * {@link AuthPrincipalAuthentication} on success.
 *
 * <h2>Flow</h2>
 * <ol>
 *   <li>Inspect the {@code Authorization} header. If absent or
 *       not a {@code Bearer} scheme, leave the
 *       {@code SecurityContextHolder} empty and let the rest of
 *       the Spring Security chain decide what to do (typically:
 *       the {@code ExceptionTranslationFilter} routes to the
 *       {@code AuthenticationEntryPoint} for protected
 *       resources; public endpoints pass through).</li>
 *   <li>Strip the {@code "Bearer "} prefix and pass the token
 *       to {@link AuthenticationProvider#supports(String)} as a
 *       fast path. If {@code false}, treat the token as
 *       untrusted and route to the entry point.</li>
 *   <li>Call {@link AuthenticationProvider#verify(String)} and
 *       map the resulting {@link AuthenticatedUser} to an
 *       {@link AuthPrincipalAuthentication}. Authorities are
 *       empty — authorization is a separate concern that lives
 *       in a future RBAC module.</li>
 *   <li>Set the {@code Authentication} on the
 *       {@code SecurityContextHolder} for the duration of the
 *       request.</li>
 * </ol>
 *
 * <h2>Failure handling</h2>
 * Token verification failures ({@link AuthenticationException})
 * are caught and translated to a request attribute set by
 * {@link AuthenticationEntryPoint#recordReason(HttpServletRequest, AuthenticationException)}.
 * The filter then delegates to the registered
 * {@link AuthenticationEntryPoint} for the actual response
 * body, ensuring a uniform {@code 401} envelope across the
 * framework.
 *
 * <h2>Thread safety</h2>
 * The filter is stateless after construction. All collaborators
 * are thread-safe (the {@code AuthenticationProvider} is
 * documented thread-safe; {@code OncePerRequestFilter} guarantees
 * a single invocation per request).
 *
 * <h2>Stateless only</h2>
 * The filter deliberately does NOT maintain a session, look up a
 * session store, or set any cookies. The framework's stance on
 * "JWT forwarded by the shell" (see
 * {@code dev-log/atoll/atoll-open-questions.md} §4) requires
 * stateless BFFs; adding session lookups here would couple the
 * auth lib to a session-store choice that doesn't exist yet.
 */
public class AuthenticationFilter extends OncePerRequestFilter {

    /**
     * The {@code Authorization} header name. Standard HTTP; kept
     * as a constant so call sites are typo-proof.
     */
    public static final String AUTHORIZATION_HEADER = "Authorization";

    /**
     * The {@code Bearer} auth scheme. RFC 6750 §2.1.
     */
    public static final String BEARER_PREFIX = "Bearer ";

    private final List<AuthenticationProvider> providers;
    private final AuthenticationEntryPoint entryPoint;

    /**
     * Construct the filter. Wired by
     * {@code AuthenticationAutoConfiguration} — Spring injects all
     * {@link AuthenticationProvider} beans in dependency order.
     *
     * @param providers  All registered providers. The filter
     *                   iterates them and picks the first one
     *                   whose {@link AuthenticationProvider#supports}
     *                   returns {@code true}. When exactly one is
     *                   on the classpath (the typical case), the
     *                   iteration is a single comparison.
     * @param entryPoint The framework's entry point for uniform
     *                   {@code 401} responses. Wired separately
     *                   so a consumer can override it.
     */
    public AuthenticationFilter(
        List<AuthenticationProvider> providers,
        AuthenticationEntryPoint entryPoint
    ) {
        if (providers == null || providers.isEmpty()) {
            throw new IllegalStateException(
                "AuthenticationFilter requires at least one "
                    + "AuthenticationProvider bean. Did the "
                    + "authentication auto-configuration load?");
        }
        this.providers = List.copyOf(providers);
        this.entryPoint = entryPoint;
    }


    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String token = extractBearerToken(request);
        if (token == null) {
            // No Authorization header. Let the rest of the chain
            // decide: public endpoints pass through; protected
            // endpoints reach ExceptionTranslationFilter, which
            // routes to the AuthenticationEntryPoint for a 401.
            filterChain.doFilter(request, response);
            return;
        }

        AuthenticationProvider provider = pickProvider(token);
        if (provider == null) {
            // Token shape doesn't match any registered provider.
            // Surface as a generic invalid-token failure.
            AuthenticationEntryPoint.recordReason(
                request,
                new com.archipelago.core.authentication.exception.InvalidTokenException(
                    "No registered AuthenticationProvider supports this token"
                )
            );
            entryPoint.commence(
                request,
                response,
                new org.springframework.security.authentication.BadCredentialsException(
                    "No registered provider supports this token"
                )
            );
            return;
        }

        AuthenticatedUser user;
        try {
            user = provider.verify(token);
        } catch (AuthenticationException e) {
            AuthenticationEntryPoint.recordReason(request, e);
            entryPoint.commence(
                request,
                response,
                new org.springframework.security.authentication.BadCredentialsException(
                    e.getMessage(),
                    e
                )
            );
            return;
        }

        AuthPrincipalAuthentication auth = new AuthPrincipalAuthentication(user, java.util.List.of());
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            filterChain.doFilter(request, response);
        } finally {
            // The framework is stateless: clear the context at
            // the end of the request so a thread-pool reuse can't
            // leak a principal to the next request.
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * Extract the {@code Bearer <token>} value from the
     * {@code Authorization} header, or return {@code null} if
     * the header is absent / malformed. Case-insensitive on the
     * scheme (RFC 7235 §2.1 — auth-scheme is case-insensitive).
     */
    private static String extractBearerToken(HttpServletRequest request) {
        String header = request.getHeader(AUTHORIZATION_HEADER);
        if (header == null || header.isBlank()) {
            return null;
        }
        if (header.length() <= BEARER_PREFIX.length()
            || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return null;
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }

    /**
     * Iterate the registered providers and return the first one
     * whose {@link AuthenticationProvider#supports} returns
     * {@code true}. The {@code supports} method is a cheap
     * format-only check, so this is fast even with several
     * providers on the classpath.
     */
    private AuthenticationProvider pickProvider(String token) {
        for (AuthenticationProvider provider : providers) {
            if (provider.supports(token)) {
                return provider;
            }
        }
        return null;
    }
}
