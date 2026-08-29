package com.archipelago.core.jpa.repository;

import com.archipelago.core.jpa.entity.ArchipelagoEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.NoRepositoryBean;

import java.util.UUID;

/**
 * Marker interface for archipelago JPA repositories.
 *
 * <p>Consuming services extend this interface instead of
 * {@link JpaRepository} directly, so the framework can:
 *
 * <ul>
 *   <li>Find every framework-managed repository via
 *       {@code Repositories#findAll()} (Spring Data's built-in
 *       mechanism for reflecting on repository interfaces).</li>
 *   <li>Apply cross-cutting concerns (auditing configuration,
 *       soft-delete, multi-tenancy) in a future iteration without
 *       touching every repository in every consumer.</li>
 *   <li>Get {@code findAll(Specification, Pageable)} and
 *       {@code count(Specification)} for free via
 *       {@link JpaSpecificationExecutor}. The pagination
 *       example's filter wiring composes a
 *       {@code Specification} from a {@code List<FilterCriteria>}
 *       and a per-projection {@code ColumnResolver}; see
 *       {@code JpaPaginationMapper.toSpecification(...)}.</li>
 * </ul>
 *
 * <p>The {@code @NoRepositoryBean} annotation tells Spring Data not
 * to try to instantiate this interface itself — only its concrete
 * subinterfaces become beans.
 *
 * <p>Usage:
 *
 * <pre>{@code
 * public interface BeachRepository extends ArchipelagoJpaRepository<Beach> { }
 * }</pre>
 *
 * <p>Note: only extends {@link ArchipelagoEntity} subclasses.
 * Every {@link ArchipelagoEntity} is implicitly
 * {@link com.archipelago.core.spring.Versioned}; the framework
 * no longer supports a {@code Long @Version} variant (see
 * {@code dev-log/forms-end-to-end-plan.md} "Concurrent cleanup:
 * {@code LongVersionedEntity} removal" for the rationale).
 * The {@code Versioned} marker itself lives in
 * {@code core:spring} (JPA-agnostic), not in
 * {@code core:spring:jpa}, so the form lib can depend on the
 * same contract without pulling in JPA.
 */
@NoRepositoryBean
public interface ArchipelagoJpaRepository<T extends ArchipelagoEntity>
        extends JpaRepository<T, UUID>, JpaSpecificationExecutor<T> {
}
