package com.archipelago.pagination.example.domain;

import com.archipelago.core.jpa.repository.ArchipelagoJpaRepository;
import org.springframework.data.domain.Pageable;

import java.util.List;

/**
 * Spring Data JPA repository for {@link Beach}. Currently
 * exposes only the form type-ahead finders; the paginated
 * shell list query joins through {@code SeaShell.beach} so
 * a dedicated beach query isn't needed for that path.
 *
 * <p>The two finder methods are Spring Data derived
 * queries — Spring Data parses the method name into a
 * JPA Criteria query at startup. The
 * {@code findByNameContainingIgnoreCaseOrderByNameAsc}
 * form supports the type-ahead's "starts-with" match
 * (the React library's {@code minQueryLength = 2} keeps
 * the query set small) and the alphabetical ordering is
 * the type-ahead's display contract.
 */
public interface BeachRepository extends ArchipelagoJpaRepository<Beach> {

    /**
     * Type-ahead finder: beaches whose name contains
     * {@code name} (case-insensitive), ordered by name
     * ascending. The {@link Pageable} caps the result
     * count (the controller passes
     * {@code PageRequest.of(0, limit)}). Empty input
     * returns the first {@code limit} beaches
     * alphabetically (see
     * {@link com.archipelago.pagination.example.form.ShellFormService#listTypeAheadBeaches}).
     */
    List<Beach> findByNameContainingIgnoreCaseOrderByNameAsc(String name, Pageable pageable);

    /**
     * Type-ahead fallback for an empty query: return the
     * first {@code pageable.size} beaches ordered by name
     * ascending.
     */
    List<Beach> findAllByOrderByNameAsc(Pageable pageable);
}
