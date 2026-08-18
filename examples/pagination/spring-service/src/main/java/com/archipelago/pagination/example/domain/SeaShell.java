package com.archipelago.pagination.example.domain;

import com.archipelago.core.jpa.entity.ArchipelagoEntity;
import com.archipelago.core.mockdata.generator.MockData;
import com.archipelago.core.mockdata.generator.MockDataEnum;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/**
 * A seashell found on a {@link Beach}. Demonstrates a one-to-many
 * from {@code Beach} to {@code SeaShell} in reverse, plus a
 * denormalised {@code sizeDisplayOrder} companion column for
 * {@link Size} sort.
 *
 * <p>Inherits the framework's entity contract from
 * {@link ArchipelagoEntity} (UUID PK, UUID {@code @Version} via
 * {@code UuidVersionJavaType}, {@code createdAt} / {@code updatedAt}
 * auditing). See {@link Beach} for the inheritance notes.
 */
@Entity
@Table(name = "sea_shell")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SeaShell extends ArchipelagoEntity {

    @MockData(MockDataEnum.DOG_BREED)
    @Column(name = "species", length = 80, nullable = false)
    private String species;

    @MockData(MockDataEnum.COLOR_NAME)
    @Column(name = "color", length = 40, nullable = false)
    private String color;

    @MockData()
    @Enumerated(EnumType.STRING)
    @Column(name = "size", length = 10, nullable = false)
    private Size size;

    @Column(name = "size_display_order", nullable = false, updatable = false)
    private Integer sizeDisplayOrder;

    @Column(name = "discovered_at", nullable = false)
    private LocalDate discoveredAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "beach_id", nullable = false,
        foreignKey = @ForeignKey(name = "fk_sea_shell_beach"))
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
