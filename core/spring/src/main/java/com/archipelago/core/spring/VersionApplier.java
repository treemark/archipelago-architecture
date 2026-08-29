package com.archipelago.core.spring;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/**
 * Copies a caller-supplied version onto a {@link Versioned}
 * entity's version field. The single line that makes the
 * framework's {@code @Version}-based optimistic locking fire.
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
 * whatever value {@code findById} loaded. If the caller-supplied
 * version differs from the entity's (because a concurrent
 * writer bumped it), the entity's version is the row's
 * current version, not the caller's stale assertion, and the
 * {@code WHERE} matches 1 row — the stale write goes through
 * and the lock is defeated. To make the lock fire, the
 * service tier must copy the caller-supplied version onto
 * the entity <em>before</em> the flush, so the {@code WHERE}
 * carries the assertion.
 *
 * <h2>The applier's contract</h2>
 *
 * <p>{@link #applyVersion(UUID, Object)} requires that the
 * entity is a {@link Versioned}. If it isn't, the applier
 * throws {@link IllegalStateException} — the defensive check
 * that catches a class-of-entity mistake (e.g. an entity
 * that extends a non-framework base class). Without this
 * check, a misconfiguration would let stale writes through
 * silently.
 *
 * <p>The applier is intentionally a static utility, not a
 * Spring bean. The service tier calls it inline:
 *
 * <pre>{@code
 * @Transactional
 * public ShellForm update(UUID id, ShellForm form) {
 *     SeaShell entity = seaShellRepository.findById(id).orElseThrow(...);
 *     mapFormOntoEntity(form, entity);
 *     VersionApplier.applyVersion(form.getVersion(), entity);  // <-- this line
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
 *
 * <p>This utility is the JPA-agnostic foundation that
 * {@code core:spring:form}'s {@code FormVersionApplier} is
 * built on top of. The form lib adds the
 * {@code FormVersioned} marker interface and a one-line
 * forwarder; the actual copy logic is here in
 * {@code core:spring}, so non-form consumers (e.g. a custom
 * service tier) can use the same mechanism without taking a
 * dependency on the form library.
 */
public final class VersionApplier {

    private static final Logger log = LoggerFactory.getLogger(VersionApplier.class);

    private VersionApplier() {
    }

    /**
     * Copy {@code newVersion} onto {@code entity}'s version
     * field. The entity must implement {@link Versioned};
     * otherwise this method throws
     * {@link IllegalStateException} (a misconfiguration the
     * framework refuses to silently mask).
     *
     * @param newVersion the version the caller asserts is
     *                   current (typically a form DTO's
     *                   version field on the write path).
     * @param entity the loaded entity, about to be saved.
     *               Must implement {@link Versioned}.
     * @throws IllegalStateException if {@code entity} does
     *         not implement {@link Versioned}.
     */
    public static void applyVersion(UUID newVersion, Object entity) {
        if (!(entity instanceof Versioned v)) {
            throw new IllegalStateException(
                "Entity " + entity.getClass().getName()
                    + " does not implement Versioned. Optimistic locking"
                    + " cannot fire; refusing to save. Either change the"
                    + " entity to extend ArchipelagoEntity (or any other"
                    + " Versioned base), or remove the applyVersion call.");
        }
        v.setVersion(newVersion);
        log.debug("Applied version {} onto entity {}", newVersion, entity.getClass().getSimpleName());
    }
}