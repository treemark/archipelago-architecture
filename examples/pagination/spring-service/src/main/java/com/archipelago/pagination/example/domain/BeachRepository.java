package com.archipelago.pagination.example.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Beach}. The paginated
 * {@code SeaShell} join query (which returns a flat {@code SeaShellRow}
 * projection) will live here in a follow-up session — the current scope
 * is just the entities and the Flyway migration.
 */
public interface BeachRepository extends JpaRepository<Beach, UUID> {
}
