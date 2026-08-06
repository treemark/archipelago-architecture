package com.archipelago.pagination.example.domain;

import com.archipelago.core.jpa.repository.ArchipelagoJpaRepository;

/**
 * Spring Data JPA repository for {@link SeaShell}. The paginated
 * {@code SeaShell} join query (which returns a flat {@code SeaShellRow}
 * projection) will be added in a follow-up session — the current scope
 * is just the entities and the Flyway migration.
 */
public interface SeaShellRepository extends ArchipelagoJpaRepository<SeaShell> {
}
