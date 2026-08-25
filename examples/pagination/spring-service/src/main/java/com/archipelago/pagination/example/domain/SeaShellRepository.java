package com.archipelago.pagination.example.domain;

import com.archipelago.core.jpa.repository.ArchipelagoJpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Spring Data JPA repository for {@link SeaShell}.
 *
 * <p>The paginated, filtered, sorted join query (which returns
 * flat {@link com.archipelago.pagination.example.shell.ShellRow}
 * projections) is built in two steps:
 * <ol>
 *   <li>{@link JpaSpecificationExecutor#findAll(org.springframework.data.jpa.domain.Specification, org.springframework.data.domain.Pageable)}
 *       returns a {@code Page<SeaShell>}. The {@code Specification}
 *       is composed by
 *       {@code JpaPaginationMapper.toSpecification(...)} from the
 *       framework's wire-level {@code FilterCriteria} list and
 *       the example's {@code ShellRowColumnResolver}. Spring Data
 *       applies the same specification to the count query
 *       automatically, so {@code totalCount} reflects the filtered
 *       set (the Session A limitation noted in
 *       {@code ShellPaginationControllerIT}'s class Javadoc is
 *       resolved by this design).</li>
 *   <li>The controller maps {@code Page<SeaShell>} to
 *       {@code Page<ShellRow>} by walking the entity page and
 *       invoking the projection constructor. This is a
 *       straightforward post-processing step; the
 *       {@code SeaShell.beach} association is
 *       {@code FetchType.LAZY} so the controller must ensure the
 *       session is still open when the projection is built (it
 *       is — the controller's
 *       {@code @Transactional(readOnly = true)} keeps the
 *       session alive for the whole request).</li>
 * </ol>
 *
 * <p>Why no {@code @Query("SELECT new ...")}: a hand-written JPQL
 * with a {@code SELECT new} projection cannot easily compose a
 * {@code Specification} (Spring Data's grammar parser fails on
 * any SpEL escape-hatch inlining inside the {@code @Query}
 * body). The trade-off is a one-line mapping in the controller
 * for a much simpler, count-correct repository.
 */
public interface SeaShellRepository
        extends ArchipelagoJpaRepository<SeaShell>, JpaSpecificationExecutor<SeaShell> {
}
