package com.archipelago.core.form;

import java.util.UUID;

/**
 * Marker interface for form DTOs that participate in the
 * framework's optimistic-locking contract. Implemented by
 * any form record / class that backs a
 * {@link com.archipelago.core.jpa.entity.ArchipelagoEntity}
 * (or any other {@link com.archipelago.core.jpa.entity.Versioned}
 * entity).
 *
 * <p>The BFF's service tier calls
 * {@link FormVersionApplier#applyVersion(FormVersioned, Object)}
 * before {@code repository.save(entity)}. That single line
 * copies the form's {@link #getVersion()} onto the entity's
 * version field, which is what makes Hibernate's
 * {@code UPDATE ... WHERE id = ? AND version = ?} clause
 * actually fire the optimistic lock. Without the copy, the
 * entity's version is whatever {@code findById} just loaded
 * (the row's current version), and a stale submission
 * succeeds silently — the lock is defeated and a concurrent
 * writer's changes are silently clobbered.
 *
 * <p>The setter exists so the framework can correct the
 * "form sent the wrong version" mistake at the boundary
 * rather than at flush time. The applier refuses to run
 * if the entity is not also
 * {@link com.archipelago.core.jpa.entity.Versioned}; that
 * defensive check is what catches a class-of-entity
 * mistake (e.g. an entity that extends a non-framework
 * base class).
 *
 * <p>Forms that back entities without a {@code @Version}
 * column (e.g. a settings page that writes to a
 * single-row config table) do not implement this interface.
 * The service tier for those forms skips the
 * {@link FormVersionApplier} call entirely. The
 * {@code FormExceptionHandler} never produces a 409 for
 * those forms (no lock to violate).
 */
public interface FormVersioned {

    /**
     * The version the form was loaded with. Echoed by the
     * React side on every submit; copied onto the entity
     * by {@link FormVersionApplier#applyVersion(FormVersioned, Object)}
     * before save.
     */
    UUID getVersion();

    /**
     * Set the version. Called by the framework only on
     * the create path (where the server-assigned version
     * needs to be written back to the form DTO before
     * returning it to the React side as the prefill for
     * the next edit). The save path's version copy is
     * done on the entity, not the form.
     */
    void setVersion(UUID version);
}
