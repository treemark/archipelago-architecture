package com.archipelago.core.spring;

import java.util.UUID;

/**
 * Marker interface for entities that carry the framework's
 * optimistic-locking {@code @Version} column. The interface
 * itself is JPA-agnostic: it declares only the two accessors
 * needed to read the version off the entity and to copy a
 * form-supplied version onto it. The JPA-side
 * {@code @Version} integration lives in {@code core:spring:jpa}
 * (which implements this interface on {@code ArchipelagoEntity}
 * and wires Hibernate's {@code UuidVersionJavaType}); the
 * form-side optimistic-locking contract lives in
 * {@code core:spring:form} (which uses this interface to copy
 * a form DTO's version onto its backing entity via
 * {@link VersionApplier}).
 *
 * <p>The interface exists to give the form lib a typed
 * contract: "copy the form's version onto this entity's
 * version field" without reflective access. The setter is
 * required because Hibernate's {@code @Version} column is
 * normally read-only from the application layer (it advances
 * automatically on flush), and copying a stale value from the
 * form onto it is exactly how the optimistic lock fires. See
 * {@code core/spring/form/README.md} "Optimistic locking" for
 * the full mechanism and the consequences of forgetting the
 * copy.
 *
 * <p>Framework invariant: UUID is the only supported
 * {@code @Version} type. There is no {@code Long @Version}
 * variant; the historical {@code LongVersionedEntity} was
 * removed once {@code UuidVersionJavaType} shipped and every
 * entity in the repository used {@code ArchipelagoEntity}.
 * See {@code dev-log/forms-end-to-end-plan.md} "Concurrent
 * cleanup: {@code LongVersionedEntity} removal" for the
 * rationale.
 */
public interface Versioned {

    /**
     * The current value of the entity's {@code @Version} column.
     * Returned to the wire on every read so the consumer can
     * echo it back on the next write.
     */
    UUID getVersion();

    /**
     * Set the value of the entity's {@code @Version} column.
     * Normally called by the framework's
     * {@link VersionApplier} on the way into a write — the
     * JPA layer does not allow application code to set the
     * version freely, but the applier runs before the
     * persistence-context flush, so the assignment takes effect
     * and Hibernate's {@code WHERE version = ?} clause uses it.
     */
    void setVersion(UUID version);
}