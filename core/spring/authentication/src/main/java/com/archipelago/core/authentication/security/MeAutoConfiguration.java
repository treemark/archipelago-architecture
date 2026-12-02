package com.archipelago.core.authentication.security;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Spring Boot auto-configuration for the framework's "me" endpoint.
 * Registers {@code GET /api/auth/me} via {@link MeController}.
 * Activates automatically when a consumer pulls in
 * {@code :core:spring:authentication} (directly or transitively
 * through a provider sibling like
 * {@code :core:spring:authentication:google}).
 *
 * <h2>Why a separate auto-config from {@link AuthenticationAutoConfiguration}</h2>
 * The existing {@link AuthenticationAutoConfiguration} wires the
 * framework's <em>validation</em> pipeline (filter + entry point).
 * This class wires the framework's <em>identity HTTP endpoint</em>
 * (the {@code /api/auth/me} {@code @RestController}). Two
 * auto-config classes because two concerns: one registers the
 * request-pipeline beans, the other registers the response-shape
 * bean. Each is registered under its own line in
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}
 * and can be opted into or out of independently if a consumer
 * ever needs to.
 *
 * <h2>Why {@code @ConditionalOnMissingBean}</h2>
 * A consumer that needs a different URL surface (e.g.
 * prefix-mounted at {@code /shell/auth/me}) or that wants to
 * compose additional runtime state into the response can supply
 * a {@link MeController} subclass bean and the auto-configured
 * default yields to it. Mirrors the framework's
 * "decoupled code over coupled code" value applied to the
 * auth-tier HTTP endpoint surface.
 */
@AutoConfiguration
public class MeAutoConfiguration {

    /**
     * The auto-configured {@code GET /api/auth/me} controller.
     * Conditional on no other {@link MeController} subclass being
     * registered so a consumer can override the framework's
     * default URL surface cleanly.
     */
    @Bean
    @ConditionalOnMissingBean
    public MeController meController() {
        return new MeController();
    }
}