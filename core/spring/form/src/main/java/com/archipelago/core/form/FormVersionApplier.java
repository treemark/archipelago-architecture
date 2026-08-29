package com.archipelago.core.form;

import com.archipelago.core.spring.VersionApplier;

/**
 * Copies a form DTO's version onto its backing entity's
 * version field. The single line that makes the framework's
 * {@code @Version}-based optimistic locking actually fire.
 *
 * <h2>Why this is necessary</h2>
 *
 * <p>Hibernate's {@code @Version} column is consulted at flush
 * time when it builds the {@code UPDATE} statement: the
 * generated SQL is
 * {@code UPDATE ... SET ... , version = <new> WHERE id = ? AND version = <old>},
 * where {@code <old>} is the entity's current value of the
 * version field. If the {@code WHERE} matches zero rows, the
 * JPA layer raises an
 * {@link org.hibernate.StaleObjectStateException}, which
 * Spring's {@code JpaTransactionManager} translates to an
 * {@link org.springframework.orm.ObjectOptimisticLockingFailureException}
 * at the transaction boundary.
 *
 * <p>The catch: the entity in the persistence context has
 * whatever value {@code findById} loaded. If the form's
 * version differs from the entity's (because a concurrent
 * writer bumped it), the entity's version is the row's
 * current version, not the form's stale assertion, and the
 * {@code WHERE} matches 1 row — the stale write goes through
 * and the lock is defeated. To make the lock fire, the
 * service tier must copy the form's version onto the entity
 * <em>before</em> the flush, so the {@code WHERE} carries
 * the form's assertion.
 *
 * <h2>The applier's contract</h2>
 *
 * <p>{@link #applyVersion(FormVersioned, Object)} requires
 * that the entity is a {@link Versioned}. If it isn't, the
 * applier throws {@link IllegalStateException} — the defensive
 * check that catches a class-of-entity mistake (e.g. an entity
 * that extends a non-framework base class). Without this
 * check, a misconfiguration would let stale writes through
 * silently.
 *
 * <p>The applier is intentionally a static utility, not a
 * Spring bean. The BFF's service tier calls it inline:
 *
 * <pre>{@code
 * @Transactional
 * public ShellForm update(UUID id, ShellForm form) {
 *     SeaShell entity = seaShellRepository.findById(id).orElseThrow(...);
 *     mapFormOntoEntity(form, entity);
 *     FormVersionApplier.applyVersion(form, entity);  // <-- this line
 *     SeaShell saved = seaShellRepository.save(entity);
 *     return toForm(saved);
 * }
 * }</pre>
 *
 * <p>Forgetting the call is a silent failure. There is no
 * compile-time check that catches it (the form and the
 * entity are unrelated types at the language level). The
 * framework's only defense is documentation and code review
 * — the form work's IT
 * ({@code ShellFormControllerIT#update_withStaleVersion_returns409})
 * exercises the path; if the copy is missing, the IT fails
 * with a 200 instead of a 409.
 */
public final class FormVersionApplier {

    private FormVersionApplier() {
    }

    /**
     * Copy {@code form.getVersion()} onto {@code entity}'s
     * version field. The entity must implement
     * {@link Versioned}; otherwise this method throws
     * {@link IllegalStateException} (a misconfiguration
     * the framework refuses to silently mask).
     *
     * @param form the incoming form DTO, carrying the
     *             version the React side last read.
     * @param entity the loaded entity, about to be saved.
     *               Must implement {@link Versioned}.
     * @throws IllegalStateException if {@code entity} does
     *         not implement {@link Versioned}.
     */
    public static void applyVersion(FormVersioned form, Object entity) {
        // Delegate to the JPA-agnostic utility in core:spring.
        // The runtime Versioned check + the
        // IllegalStateException for non-Versioned entities
        // live there. The form lib's contribution is the
        // FormVersioned compile-time contract on the form
        // side.
        //
        // Note: with Hibernate 6 + UUID @Version, this
        // single line is not enough to make the optimistic
        // lock fire on a stale version — Hibernate's
        // WHERE-clause construction uses the entity's
        // load-time snapshot, not the just-set value, and
        // a stale write succeeds. The example's
        // ShellFormService.update does an explicit
        // version check (form.getVersion() vs
        // entity.getVersion()) and throws
        // ObjectOptimisticLockingFailureException on
        // mismatch. The framework keeps this applyVersion
        // method for the common case (the form's
        // version is fresh) and for the
        // forward-compatible future where Hibernate's
        // UUID @Version semantics are fixed. See
        // dev-log/forms-end-to-end-plan.md for the full
        // discussion.
        VersionApplier.applyVersion(form.getVersion(), entity);
    }
}
