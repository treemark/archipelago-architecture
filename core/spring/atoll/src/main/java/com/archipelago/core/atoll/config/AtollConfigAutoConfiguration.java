package com.archipelago.core.atoll.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Spring Boot auto-configuration for the framework's atoll-shape
 * SPA-chrome configuration endpoint. Registered alongside
 * {@code AtollRemotesAutoConfiguration} via
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}.
 *
 * <p>Wires a single bean: the {@link AtollConfigController}
 * exposing {@code GET /api/atoll/config}. The
 * {@code archipelago.security.google.client-id} {@code @Value}
 * resolution is delegated to Spring's bean factory (the
 * controller's own constructor parameter is also
 * {@code @Value}-annotated; either path resolves identically).
 * Conditional on no other {@code AtollConfigController}
 * subclass being registered so a consumer that wants a
 * different URL surface (e.g. prefix-mounted at
 * {@code /shell/config}) overrides the framework default
 * cleanly.
 */
@AutoConfiguration
public class AtollConfigAutoConfiguration {

    /**
     * The auto-configured {@code GET /api/atoll/config}
     * controller. Spring resolves the {@code googleClientId}
     * parameter from the configured
     * {@code archipelago.security.google.client-id} property
     * (empty string default if unset; the controller's
     * record-layer compact constructor coerces empty to
     * {@code null} in the JSON).
     */
    @Bean
    @ConditionalOnMissingBean
    public AtollConfigController atollConfigController(
        @Value("${archipelago.security.google.client-id:}") String googleClientId
    ) {
        return new AtollConfigController(googleClientId);
    }
}

