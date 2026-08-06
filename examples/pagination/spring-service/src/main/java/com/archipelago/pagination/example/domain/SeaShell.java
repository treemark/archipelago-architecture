package com.archipelago.pagination.example.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A seashell found on a {@link Beach}. Demonstrates a one-to-many
 * from {@code Beach} to {@code SeaShell} in reverse, plus a
 * denormalised {@code sizeDisplayOrder} companion column for
 * {@link Size} sort.
 *
 * <p>Primary key is a UUID via {@link UuidGenerator}. The
 * optimistic-locking version column is a {@code Long} (see
 * {@link Beach} for the rationale on why we deviated from the
 * initially-specified UUID version column).
 */
@Entity
@Table(name = "sea_shell")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class SeaShell {

    @Id
    @UuidGenerator
    @Column(name = "id", columnDefinition = "uuid", nullable = false, updatable = false)
    private UUID id;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "species", length = 80, nullable = false)
    private String species;

    @Column(name = "color", length = 40, nullable = false)
    private String color;

    @Enumerated(EnumType.STRING)
    @Column(name = "size", length = 10, nullable = false)
    private Size size;

    @Column(name = "size_display_order", nullable = false, updatable = false)
    private Integer sizeDisplayOrder;

    @Column(name = "discovered_at", nullable = false)
    private LocalDate discoveredAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "beach_id", nullable = false,
        foreignKey = @jakarta.persistence.ForeignKey(name = "fk_sea_shell_beach"))
    private Beach beach;

    /**
     * Populate the denormalised {@code sizeDisplayOrder} companion
     * column from the {@link Size} enum before the row is inserted.
     * Runs once per entity lifecycle (Hibernate calls
     * {@code @PrePersist} only for initial inserts, not for updates),
     * so a future change to the enum's {@code displayOrder} values
     * only affects rows inserted after the change.
     */
    @PrePersist
    void onInsert() {
        if (size != null) {
            this.sizeDisplayOrder = size.displayOrder();
        }
    }
}
