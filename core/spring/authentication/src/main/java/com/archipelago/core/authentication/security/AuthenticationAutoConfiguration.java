package com.archipelago.core.authentication.security;

import com.archipelago.core.authentication.spi.AuthenticationProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

import java.util.List;

/**
 * Spring Boot auto-configuration for the framework's
 * authentication contracts. Registered via
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}
 * (single line:
 * {@code com.archipelago.core.authentication.security.AuthenticationAutoConfiguration}).
 * Activates automatically when a consumer pulls in
 * {@code :core:spring:authentication}.
 *
 * <h2>Beans wired here</h2>
 * <ul>
 *   <li>{@link AuthenticationEntryPoint} — uniform {@code 401}
 *       writer. Conditional on no other
 *       {@link AuthenticationEntryPoint} being registered.</li>
 *   <li>{@link AuthenticationFilter} — the framework's servlet
 *       filter. Wires all {@link AuthenticationProvider} beans
 *       + the entry point.</li>
 * </ul>
 *
 * <p>No {@link AuthenticationProvider} bean is registered here —
 * the SPI is provider-specific. Each provider sibling module
 * ({@code :google}, {@code :microsoft}, {@code :auth0}, ...)
 * ships its own auto-configuration that registers an
 * {@code AuthenticationProvider} bean via
 * {@code @ConditionalOnMissingBean(AuthenticationProvider.class)}.
 * This module wires the framework's plumbing once; provider
 * modules register themselves as providers once.
 *
 * <h2>Why {@code @ConditionalOnMissingBean} on every bean</h2>
 * The framework's strong-typing value (see
 * {@code documentation/architecture/fundamentals.md} §"Strong
 * typing over weak typing") means a consumer that needs a
 * different entry point, a different filter, or a different
 * provider should be able to swap any of them without
 * subclassing the framework. Each
 * {@code @ConditionalOnMissingBean} declares the framework's
 * default and yields to a consumer-supplied alternative.
 */
@AutoConfiguration
public class AuthenticationAutoConfiguration {

    /**
     * The uniform {@code 401} writer. Conditional on no other
     * {@link AuthenticationEntryPoint} being registered so a
     * consumer can supply their own (e.g. with i18n-aware
     * messages).
     */
    @Bean
    @ConditionalOnMissingBean
    public AuthenticationEntryPoint authenticationEntryPoint(
        ObjectMapper objectMapper
    ) {
        return new AuthenticationEntryPoint(objectMapper);
    }

    /**
     * The framework's servlet filter. Wires all registered
     * {@link AuthenticationProvider} beans in dependency order;
     * the filter picks the first one whose
     * {@link AuthenticationProvider#supports} returns
     * {@code true}. Conditional on no other
     * {@link AuthenticationFilter} subclass being registered.
     */
    @Bean
    @ConditionalOnMissingBean
    public AuthenticationFilter authenticationFilter(
        List<AuthenticationProvider> providers,
        AuthenticationEntryPoint entryPoint
    ) {
        return new AuthenticationFilter(providers, entryPoint);
    }
}
