package com.archipelago.core.atoll.remotes;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.List;

/**
 * Spring Boot auto-configuration for the framework's atoll-shape
 * BFF library. Registered via
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}
 * (single line:
 * {@code com.archipelago.core.atoll.remotes.AtollRemotesAutoConfiguration}).
 * Activates automatically when a consumer pulls in
 * {@code :core:spring:atoll}.
 *
 * <h2>Beans wired here</h2>
 * <ul>
 *   <li>{@link AtollRemotesProperties} — bound from
 *       {@code atoll.*} via
 *       {@link EnableConfigurationProperties}. The record's
 *       {@code islands} component holds the {@code List<IslandDescriptor>}
 *       (the cross-cutting atoll-shape BFF payload).</li>
 *   <li>{@link AtollRemotesController} — the auto-configured
 *       {@code GET /api/atoll/remotes} endpoint.
 *       {@link ConditionalOnMissingBean} so a consumer that wants
 *       a different URL surface (e.g. prefix-mounted at
 *       {@code /shell/remotes}) overrides the default cleanly.</li>
 * </ul>
 *
 * <h2>Why no separate {@code List<IslandDescriptor>} bean</h2>
 * The controller reads the bound properties directly. Exposing a
 * separate {@code List<IslandDescriptor>} bean would be redundant
 * (any consumer that wants the list can call the controller
 * via {@code GET /api/atoll/remotes}; in-process consumers can
 * inject the controller itself). The framework's
 * "decoupled code over coupled code" value (see
 * {@code documentation/architecture/fundamentals.md}) doesn't
 * require a second bean for the same payload.
 */
@AutoConfiguration
@EnableConfigurationProperties(AtollRemotesProperties.class)
public class AtollRemotesAutoConfiguration {

    /**
     * The auto-configured {@code GET /api/atoll/remotes} controller.
     * Conditional on no other {@link AtollRemotesController} subclass
     * being registered so a consumer that wants a different URL
     * surface (or that wants to combine the list with additional
     * runtime state) can override the framework's default cleanly.
     */
    @Bean
    @ConditionalOnMissingBean
    public AtollRemotesController atollRemotesController(
        AtollRemotesProperties properties
    ) {
        return new AtollRemotesController(properties);
    }

    /**
     * The bound islands list exposed as a bean. Useful for in-process
     * consumers that want to read the list without a HTTP round-trip
     * (e.g. a server-rendered page that needs the menu at startup).
     * Mirrors the {@code @ConditionalOnMissingBean} guard on the
     * controller so consumers can swap the source (e.g. a
     * SSM-Parameter-Store-backed implementation in production;
     * Q2's production path).
     */
    @Bean
    @ConditionalOnMissingBean(name = "atollIslands")
    public List<IslandDescriptor> atollIslands(AtollRemotesProperties properties) {
        return properties.islands();
    }
}