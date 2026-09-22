package com.archipelago.core.authentication.google;

import com.archipelago.core.authentication.spi.AuthenticationProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Spring Boot auto-configuration for the Google authentication
 * provider. Registered via
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}
 * (single line:
 * {@code com.archipelago.core.authentication.google.GoogleAuthenticationAutoConfiguration}).
 * Activates automatically when a consumer pulls in
 * {@code :core:spring:authentication:google}.
 *
 * <p>This configuration is the ONLY thing in {@code :google}
 * beyond {@link GoogleAuthenticationProvider} and
 * {@link GoogleAuthenticationProperties}. It binds the
 * provider-specific config properties and registers the provider
 * as an {@link AuthenticationProvider} bean so the framework's
 * {@code AuthenticationFilter} can discover it.
 *
 * <h2>Beans wired here</h2>
 * <ul>
 *   <li>{@link GoogleAuthenticationProperties} — bound from
 *       {@code archipelago.security.google.*} via
 *       {@link EnableConfigurationProperties}.</li>
 *   <li>{@link GoogleAuthenticationProvider} — registered as an
 *       {@link AuthenticationProvider} bean. Conditional on no
 *       other provider being present so a consumer that brings
 *       their own implementation overrides the default
 *       cleanly.</li>
 * </ul>
 *
 * <h2>Why no filter / entry-point beans here</h2>
 * Those are owned by the framework's authentication aggregator
 * ({@code :core:spring:authentication}'s
 * {@code AuthenticationAutoConfiguration}). Adding a second
 * filter / entry-point bean here would conflict with the
 * {@code @ConditionalOnMissingBean} guards there. Provider
 * modules register a provider; the aggregator wires the
 * framework's plumbing once.
 */
@AutoConfiguration
@EnableConfigurationProperties(GoogleAuthenticationProperties.class)
public class GoogleAuthenticationAutoConfiguration {

    /**
     * The Google authentication provider. Registered with the
     * SPI type so the framework's filter chain picks it up
     * automatically. Conditional on no other
     * {@link AuthenticationProvider} being present so a
     * consumer that brings their own implementation
     * (e.g. a custom Nimbus JOSE+JWT-backed verifier) overrides
     * the default cleanly.
     */
    @Bean
    @ConditionalOnMissingBean(AuthenticationProvider.class)
    public AuthenticationProvider googleAuthenticationProvider(
        GoogleAuthenticationProperties properties
    ) {
        return new GoogleAuthenticationProvider(properties);
    }
}
