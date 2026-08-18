package com.archipelago.pagination.example.domain;

import com.archipelago.core.jpa.entity.ArchipelagoEntity;
import com.archipelago.core.mockdata.generator.MockData;
import com.archipelago.core.mockdata.generator.MockDataEnum;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A beach where {@link SeaShell}s are found.
 *
 * <p>Inherits the framework's entity contract from
 * {@link ArchipelagoEntity}:
 *
 * <ul>
 *   <li>UUID primary key (Hibernate 6's {@code @UuidGenerator} on insert).</li>
 *   <li>UUID {@code @Version} for optimistic locking, populated by
 *       {@code core/spring/jpa}'s {@code UuidVersionJavaType} SPI
 *       (UUIDv7, lexicographically time-ordered — see
 *       {@code dev-log/pagination-table-skeleton.md} session 3 for the
 *       multi-master replication rationale).</li>
 *   <li>Auditing {@code createdAt} / {@code updatedAt} timestamps,
 *       populated by Spring Data JPA's auditing listener (enabled by
 *       {@code JpaConfiguration} in {@code core/spring/jpa}).</li>
 * </ul>
 *
 * <p>The {@code @JdbcTypeCode(SqlTypes.UUID)} on the version field is
 * inherited from {@code ArchipelagoEntity}; the
 * {@code UuidVersionTypeContributor} registers the type for the
 * {@code UUID} class at Hibernate bootstrap, so no per-field
 * {@code @Type(...)} annotation is needed.
 *
 * <p>Note on Lombok: {@code @Getter}, {@code @Setter}, and a protected
 * {@code @NoArgsConstructor} are inherited from {@code ArchipelagoEntity},
 * so this class deliberately does <b>not</b> redeclare them — doing so
 * would generate duplicate accessors and a redundant public no-args
 * constructor that would expose the JPA-required protected form.
 */
@Entity
@Table(name = "beach")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Beach extends ArchipelagoEntity {

    @MockData(MockDataEnum.HOBBIT_LOCATION)
    @Column(name = "name", length = 120, nullable = false)
    private String name;

    @MockData(MockDataEnum.ADDRESS_COUNTRY)
    @Column(name = "region", length = 120, nullable = false)
    private String region;
}
