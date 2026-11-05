package com.archipelago.core.authentication.google.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Spring Boot auto-configuration for the framework's
 * google-auth-shape SPA-chrome configuration endpoint.
 * Registered alongside {@code GoogleAuthenticationAutoConfiguration}
 * (at the parent package) via
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}.
 *
 * <p>Wires a single bean: the
 * {@link GoogleAuthenticationConfigurationController} exposing
 * {@code GET /api/auth/google/config}. The
 * {@code archipelago.security.google.client-id} {@code @Value}
 * resolution is delegated to Spring's bean factory (the
 * controller's own constructor parameter is also
 * {@code @Value}-annotated; either path resolves identically).
 * Conditional on no other
 * {@code GoogleAuthenticationConfigurationController} subclass
 * being registered so a consumer that wants a different URL
 * surface (e.g. prefix-mounted at {@code /auth/google/config})
 * overrides the framework default cleanly.
 *
 * <p>Migrated from {@code core.spring.atoll} in Session I of
 * {@code dev-log/authentication/atoll-integration-session-I-google-auth-config-refactor.md}.
 * The endpoint is google-provider-specific; it lives with
 * the {@code :google} provider sibling alongside
 * {@link GoogleAuthenticationProvider}, not with the atoll lib.
 */
@AutoConfiguration
public class GoogleAuthenticationConfigurationAutoConfiguration {

    /**
     * The auto-configured {@code GET /api/auth/google/config}
     * controller. Spring resolves the {@code googleClientId}
     * parameter from the configured
     * {@code archipelago.security.google.client-id} property
     * (empty string default if unset; the controller's
     * record-layer compact constructor coerces empty to
     * {@code null} in the JSON).
     */
    @Bean
    @ConditionalOnMissingBean
    public GoogleAuthenticationConfigurationController googleAuthenticationConfigurationController(
        @Value("${archipelago.security.google.client-id:}") String googleClientId
    ) {
        return new GoogleAuthenticationConfigurationController(googleClientId);
    }
}