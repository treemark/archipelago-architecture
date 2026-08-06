package com.archipelago.core.jpa.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Framework-wide JPA configuration. Centralises the conventions every
 * archipelago Spring service should follow:
 *
 * <ul>
 *   <li><b>JPA auditing</b> is enabled so {@code @CreatedDate} and
 *       {@code @LastModifiedDate} on {@link
 *       com.archipelago.core.jpa.entity.ArchipelagoEntity} populate
 *       automatically.</li>
 *   <li><b>JPA repository scanning</b> is bounded to the consuming
 *       service's package tree by default. The base package is
 *       overridable via the {@code archipelago.jpa.repositories.base-package}
 *       property — when the property is unset, Spring Data falls back
 *       to {@code @SpringBootApplication}'s package.</li>
 *   <li><b>Transaction management</b> is enabled so
 *       {@code @Transactional} on service-layer beans just works
 *       without each service having to remember to annotate its
 *       application class.</li>
 * </ul>
 *
 * <p>This configuration is registered as a Spring Boot auto-configuration
 * via
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports},
 * so it applies to every consuming service that has
 * {@code spring-boot-starter-data-jpa} on the classpath (i.e. every
 * consumer of {@code core:spring:jpa}).
 *
 * <p>Intentionally <b>not</b> configured here (consumers set these in
 * their own {@code application.yml}):
 *
 * <ul>
 *   <li>{@code spring.jpa.hibernate.ddl-auto} — dev / test / prod want
 *       different values ({@code validate} in prod, {@code create-drop}
 *       in dev). Setting a default here would mask caller intent.</li>
 *   <li>{@code spring.jpa.open-in-view} — the framework recommends
 *       {@code false}, but enforcing it here would break a consumer
 *       that legitimately needs OSIV (rare, but possible). The
 *       framework's recommended value is documented in the
 *       {@code core/spring/jpa} README; callers should set it
 *       explicitly in their {@code application.yml}.</li>
 *   <li>{@code spring.datasource.*} — vendor-specific. The
 *       consumer picks the driver, the URL, the credentials.</li>
 * </ul>
 */
@Configuration
@EnableJpaAuditing
@EnableTransactionManagement
@EnableJpaRepositories(basePackages = "${archipelago.jpa.repositories.base-package:}")
public class JpaConfiguration {

    // Marker. All wiring is annotation-driven.
    //
    // @ConditionalOnMissingBean on @EnableJpaAuditing would be tempting
    // here, but @EnableJpaAuditing doesn't expose a bean of its own —
    // the auditing handler is registered programmatically by the
    // annotation processor. If a consumer needs to disable auditing
    // (e.g. for a read-only reporting service), they can use
    // @SpringBootApplication(exclude = JpaConfiguration.class) or set
    // archipelago.jpa.auditing.enabled=false (not implemented yet;
    // add a @ConditionalOnProperty if/when a real need surfaces).
    //
    // The repositories base-package is also conditional via the
    // ${...:default} placeholder on @EnableJpaRepositories above, so
    // an empty/unset property delegates to the
    // @SpringBootApplication package.
}
