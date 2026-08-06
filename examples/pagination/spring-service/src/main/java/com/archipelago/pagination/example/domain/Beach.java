package com.archipelago.pagination.example.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

import java.util.UUID;

/**
 * A beach where {@link SeaShell}s are found.
 *
 * <p>Primary key is a UUID (per the team's "same DB in tests and
 * examples as we would in production" direction); Hibernate 6's
 * {@link UuidGenerator} generates the value at insert time.
 *
 * <p>The optimistic-locking version column is a {@code Long} (the
 * standard Hibernate-supported {@code @Version} type). The team
 * initially specified a UUID version column, but Hibernate 6 does
 * not natively support {@code UUID} as a {@code @Version} type —
 * its {@code EntityVersionMappingImpl} requires a
 * {@code VersionJavaType}, and only {@code Integer}/{@code Long}/
 * {@code Short}/{@code Timestamp} ship with one. Implementing a
 * custom {@code UserType<UUID>} that extends
 * {@code AbstractBasicJavaType<UUID>} and registers as a version
 * type is deferred to a follow-up session. See
 * {@code dev-log/pagination-table-skeleton.md} §"Deferred" for the
 * concrete next step.
 */
@Entity
@Table(name = "beach")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class Beach {

    @Id
    @UuidGenerator
    @Column(name = "id", columnDefinition = "uuid", nullable = false, updatable = false)
    private UUID id;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "name", length = 120, nullable = false)
    private String name;

    @Column(name = "region", length = 40, nullable = false)
    private String region;
}
