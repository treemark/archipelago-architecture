package com.archipelago.core.authentication.security;

import com.archipelago.core.authentication.spi.AuthenticatedUser;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

import java.util.Collection;

/**
 * Spring Security {@link AbstractAuthenticationToken} that carries
 * the framework's {@link AuthenticatedUser} as its principal. Wired
 * into the {@code SecurityContextHolder} by the framework's
 * {@code AuthenticationFilter} after a successful
 * {@link com.archipelago.core.authentication.spi.AuthenticationProvider#verify}.
 *
 * <p>Controllers and AOP advice retrieve the principal via
 * {@code authentication.getPrincipal()} and cast it to
 * {@link AuthenticatedUser} to access the typed claim accessor.
 *
 * <h2>Authorities</h2>
 * Granted authorities are populated by the future
 * {@code core/spring/authentication/rbac} module's
 * {@code AuthenticationFilter} (or by a subclass of the framework's
 * filter that calls the role resolver). Today, the framework
 * ships no role-resolving filter — the filter delegates to the
 * {@code RoleResolver} bean only when one is present on the
 * classpath (mirroring the {@code @ConditionalOnBean} gate on
 * {@code RequiresRoleAspect}). A consumer without RBAC gets an
 * empty authority collection.
 *
 * <p>The class is immutable after construction. The
 * {@code super(...)} call to {@code AbstractAuthenticationToken}
 * marks the token as authenticated.
 */
public class AuthPrincipalAuthentication extends AbstractAuthenticationToken {

    private static final long serialVersionUID = 1L;

    private final AuthenticatedUser principal;

    /**
     * Construct an authenticated token with the given principal
     * and granted authorities.
     *
     * @param principal  The verified user. Never {@code null}.
     * @param authorities The granted authorities (roles, scopes,
     *                    ...). May be empty when no RBAC module
     *                    is on the classpath.
     */
    public AuthPrincipalAuthentication(
        AuthenticatedUser principal,
        Collection<? extends GrantedAuthority> authorities
    ) {
        super(authorities == null ? java.util.List.of() : authorities);
        this.principal = principal;
        super.setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        // Bearer tokens are short-lived and the framework
        // deliberately does not retain them after verification.
        // Returning null here is the Spring Security convention
        // for "credentials are not stored on the principal".
        return null;
    }

    @Override
    public AuthenticatedUser getPrincipal() {
        return principal;
    }

    @Override
    public String getName() {
        // Spring Security uses this for logging and as the
        // default principal name when the caller didn't request
        // the typed principal. Prefer the verified email if
        // present, falling back to the stable IdP id.
        String email = principal.email();
        return email != null ? email : principal.id();
    }
}
