package com.archipelago.core.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.UUID;

/**
 * Variant of {@link ArchipelagoEntity} that uses a {@code Long} version
 * column instead of a {@code UUID} version column.
 *
 * <p>Hibernate 6 does <b>not</b> support {@code UUIDJavaType} as a
 * {@code VersionJavaType} out of the box. {@link ArchipelagoEntity}
 * declares the version as {@code UUID} so the eventual SPI fix lands
 * in a single place, but until that fix ships, code that needs the
 * optimistic-locking column to actually advance on update should
 * extend this class instead.
 *
 * <p>Both base classes share the same {@code id} / {@code createdAt} /
 * {@code updatedAt} contract — only the version-column type differs.
 * The framework's recommended migration path is:
 *
 * <ol>
 *   <li>Ship entities against {@code LongVersionedEntity} (works
 *       today, matches the existing example's
 *       {@code examples/pagination/spring-service} entities).</li>
 *   <li>Land the custom {@code VersionJavaType<UUID>} in
 *       {@code core/spring/jpa} (see dev-log deferred work).</li>
 *   <li>Switch all entities to {@code ArchipelagoEntity} via a single
 *       find-and-replace; the {@code @Column(name = "version")} name
 *       stays the same, only the Java type changes from
 *       {@code Long} to {@code UUID}.</li>
 * </ol>
 *
 * <p>See {@code dev-log/pagination-table-skeleton.md} "Spec deviations
 * — @Version column type" for the upstream Hibernate issue and the
 * link to the bug report.
 */
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class LongVersionedEntity {

    @Id
    @GeneratedValue
    @UuidGenerator
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Version
    @Column(name = "version", nullable = false, updatable = true)
    private Long version;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
