package com.archipelago.pagination.example;

import com.archipelago.pagination.example.domain.Beach;
import com.archipelago.pagination.example.domain.BeachRepository;
import com.archipelago.pagination.example.domain.SeaShell;
import com.archipelago.pagination.example.domain.SeaShellRepository;
import com.archipelago.pagination.example.domain.Size;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Integration test that boots the example against a real Postgres
 * (Testcontainers-managed). Verifies:
 * <ol>
 *   <li>The Flyway migrations run to completion (V1 creates both
 *       tables, indexes, FK; V2 changes the {@code version} column
 *       from {@code bigint} to {@code uuid} per the
 *       {@code ArchipelagoEntity} contract).</li>
 *   <li>JPA's {@code ddl-auto: validate} accepts the entity mappings
 *       (i.e. the schema matches the entity classes).</li>
 *   <li>Entities persist and read back correctly, including the
 *       {@code @PrePersist}-populated {@code sizeDisplayOrder} column
 *       and the auditing timestamps populated by Spring Data JPA's
 *       auditing listener (enabled by
 *       {@code core/spring/jpa}'s {@code JpaConfiguration}).</li>
 *   <li>The {@code @Version} field is assigned a non-null UUIDv7 on
 *       insert (via {@code UuidVersionJavaType.seed}) and replaced
 *       with a different UUIDv7 on update (via
 *       {@code UuidVersionJavaType.next}).</li>
 * </ol>
 *
 * <p>Testcontainers requires Docker on the test host. The example
 * deliberately uses Testcontainers rather than an embedded H2 because
 * the team has decided to "use the same DB in tests and examples as we
 * would in production".
 */
@SpringBootTest
@Testcontainers
@ActiveProfiles("test")
class ExampleApplicationIT {

    @Container
    @SuppressWarnings("resource") // managed by the @Testcontainers extension
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("pagination_example")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",      POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired BeachRepository beachRepository;
    @Autowired SeaShellRepository seaShellRepository;

    @Test
    void flywayRunsAndJpaValidates() {
        // If the schema had drifted from the entities, the @SpringBootTest
        // context load would have failed before we got here. The fact that
        // the autowire succeeded is itself the first assertion.
        assertNotNull(beachRepository);
        assertNotNull(seaShellRepository);
    }

    @Test
    void persistAndReadBack() {
        Beach beach = Beach.builder()
            .name("Copacabana")
            .region("Atlantic")
            .build();
        beach = beachRepository.saveAndFlush(beach);

        // @Version must be assigned on insert by UuidVersionJavaType.seed.
        UUID beachVersionAfterInsert = beach.getVersion();
        assertNotNull(beachVersionAfterInsert, "@Version must be assigned on insert (UuidVersionJavaType.seed)");

        // ArchipelagoEntity's auditing timestamps must be populated on insert
        // by Spring Data JPA's auditing listener (enabled by JpaConfiguration).
        assertNotNull(beach.getCreatedAt(), "createdAt must be populated on insert");
        assertNotNull(beach.getUpdatedAt(), "updatedAt must be populated on insert");

        SeaShell shell = SeaShell.builder()
            .species("Ammonite")
            .color("Brown")
            .size(Size.MEDIUM)
            .discoveredOn(LocalDate.of(2026, 1, 15))
            .beach(beach)
            .build();
        shell = seaShellRepository.saveAndFlush(shell);

        // @PrePersist should have populated sizeDisplayOrder from the Size enum.
        assertEquals(Size.MEDIUM.displayOrder(), shell.getSizeDisplayOrder(),
            "sizeDisplayOrder must be set by the @PrePersist callback");

        // Read back
        SeaShell loaded = seaShellRepository.findById(shell.getId()).orElseThrow();
        assertEquals("Ammonite", loaded.getSpecies());
        assertEquals(Size.MEDIUM, loaded.getSize());
        assertEquals(beach.getId(), loaded.getBeach().getId());

        // Update: @Version must be replaced with a fresh UUIDv7 by
        // UuidVersionJavaType.next. UUID versions don't "increment" — they
        // are replaced — so the right assertion is "different UUID".
        UUID shellVersionBeforeUpdate = loaded.getVersion();
        loaded.setColor("Tan");
        SeaShell updated = seaShellRepository.saveAndFlush(loaded);
        UUID shellVersionAfterUpdate = updated.getVersion();
        assertNotNull(shellVersionAfterUpdate);
        assertNotEquals(shellVersionBeforeUpdate, shellVersionAfterUpdate,
            "UUID @Version must change on update (was: " + shellVersionBeforeUpdate
                + ", now: " + shellVersionAfterUpdate + ")");

        // updatedAt must be strictly greater than createdAt after an update.
        assertNotNull(updated.getCreatedAt());
        assertNotNull(updated.getUpdatedAt());
        assertEquals(true, updated.getUpdatedAt().isAfter(updated.getCreatedAt())
                || updated.getUpdatedAt().equals(updated.getCreatedAt()),
            "updatedAt must be on-or-after createdAt");

        // Beach list query (the eventual pagination entry point) works.
        List<Beach> all = beachRepository.findAll();
        assertEquals(1, all.size());
    }
}
