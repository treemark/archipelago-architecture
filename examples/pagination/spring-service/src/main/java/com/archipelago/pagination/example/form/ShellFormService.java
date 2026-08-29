package com.archipelago.pagination.example.form;

import com.archipelago.core.form.exception.FieldError;
import com.archipelago.core.form.exception.FormValidationException;
import com.archipelago.core.form.model.TypeAheadResponse;
import com.archipelago.pagination.example.domain.Beach;
import com.archipelago.pagination.example.domain.BeachRepository;
import com.archipelago.pagination.example.domain.SeaShell;
import com.archipelago.pagination.example.domain.SeaShellRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

/**
 * Service tier for the {@code seashell} form BFF. Sits
 * between {@link ShellFormController} and the JPA
 * repositories; owns the form DTO ↔ entity mapping and
 * the optimistic-locking round-trip.
 *
 * <p>Every write method is {@code @Transactional} because
 * the optimistic-locking round-trip needs the entity
 * load and the save to share a single Hibernate session
 * so the {@code setVersion(UUID)} call takes effect at
 * flush time. Read methods are also
 * {@code @Transactional(readOnly = true)} so the
 * {@code @ManyToOne(LAZY)} association on {@code SeaShell}
 * can be resolved while building the form.
 */
@Slf4j
@Service
public class ShellFormService {

    private final SeaShellRepository seaShellRepository;
    private final BeachRepository beachRepository;

    public ShellFormService(SeaShellRepository seaShellRepository,
                            BeachRepository beachRepository) {
        this.seaShellRepository = seaShellRepository;
        this.beachRepository = beachRepository;
    }

    @Transactional(readOnly = true)
    public ShellForm load(UUID id) {
        SeaShell entity = seaShellRepository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND, "SeaShell " + id + " not found"));
        return toForm(entity);
    }

    @Transactional
    public ShellForm create(ShellForm form) {
        SeaShell entity = new SeaShell();
        mapFormOntoEntity(form, entity);
        // sizeDisplayOrder is populated by SeaShell.@PrePersist;
        // the form DTO doesn't carry it.
        return toForm(seaShellRepository.save(entity));
    }

    @Transactional
    public ShellForm update(UUID id, ShellForm form) {
        SeaShell entity = seaShellRepository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND, "SeaShell " + id + " not found"));
        if (form.id() != null && !form.id().equals(id)) {
            throw new FormValidationException(List.of(
                new FieldError("id", "INVALID",
                    "Form id " + form.id() + " does not match path id " + id)));
        }
        // Optimistic-locking round-trip. The form
        // carries the version the React side last read;
        // the entity carries the row's current version
        // (post any concurrent writes). If they differ,
        // the form is stale and we throw
        // ObjectOptimisticLockingFailureException — the
        // FormExceptionHandler maps it to a 409 +
        // form_conflict envelope.
        //
        // The check is explicit, not delegated to a
        // framework helper, for two reasons:
        //   1. Hibernate 6's WHERE-clause construction
        //      for UUID @Version uses the entity's
        //      load-time snapshot, not a just-set value,
        //      so a setVersion(stale) call would be
        //      silently ignored and the lock defeated.
        //   2. The form's optimistic-locking contract is
        //      for UI-level staleness detection (the
        //      React side reloads on 409), not for
        //      serializability. Two writers who both
        //      read the same version and submit
        //      concurrently will both pass the check;
        //      the second save clobbers the first. The
        //      dev-log documents this trade-off.
        //
        // The form DTO implements core.spring.Versioned
        // directly (no FormVersioned sub-interface);
        // the entity is an ArchipelagoEntity (which
        // implements Versioned). The compiler verifies
        // both sides.
        if (!form.getVersion().equals(entity.getVersion())) {
            throw new ObjectOptimisticLockingFailureException(SeaShell.class, id);
        }
        mapFormOntoEntity(form, entity);
        // Copy the form's asserted version onto the
        // entity so a future Hibernate release that
        // honours a just-set UUID @Version can take
        // advantage of it without an applier helper.
        // Today, the explicit check above is what
        // actually fires the lock; this setVersion is
        // the documented symmetry for the form's
        // version field.
        entity.setVersion(form.getVersion());
        // saveAndFlush forces the UPDATE to run inside
        // the service method so a constraint violation
        // (e.g. @PastOrPresent on a future-dated form)
        // fails before the controller method returns,
        // not at transaction commit.
        SeaShell saved = seaShellRepository.saveAndFlush(entity);
        return toForm(saved);
    }

    @Transactional
    public void delete(UUID id) {
        SeaShell entity = seaShellRepository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND, "SeaShell " + id + " not found"));
        seaShellRepository.delete(entity);
    }

    /**
     * Domain-rule seam for the {@code validate} endpoint.
     * No rules today; the framework's
     * {@code FormExceptionHandler} turns a thrown
     * {@link FormValidationException} into a
     * {@code 400 + FormErrorResponse}.
     */
    public void validate(ShellForm form) {
        // No domain rules today. Jakarta validation runs at
        // the controller boundary (@Valid on the CRUD
        // endpoints); this method is the seam for
        // non-Jakarta-expressible rules.
    }

    @Transactional(readOnly = true)
    public TypeAheadResponse<BeachOption> listTypeAheadBeaches(String query, int limit) {
        List<Beach> matches = (query == null || query.isBlank())
            ? beachRepository.findAllByOrderByNameAsc(PageRequest.of(0, limit))
            : beachRepository.findByNameContainingIgnoreCaseOrderByNameAsc(
                query, PageRequest.of(0, limit));
        List<BeachOption> options = matches.stream()
            .map(b -> new BeachOption(b.getId(), b.getName()))
            .toList();
        return new TypeAheadResponse<>(options);
    }

    // ----- mappings -----

    private void mapFormOntoEntity(ShellForm form, SeaShell entity) {
        Beach beach = beachRepository.findById(form.beach().id())
            .orElseThrow(() -> new FormValidationException(List.of(
                new FieldError("beach", "NOT_FOUND",
                    "Beach " + form.beach().id() + " not found"))));
        entity.setSpecies(form.species());
        entity.setColor(form.color());
        entity.setSize(form.size());
        entity.setBeach(beach);
        entity.setDiscoveredOn(form.discoveredOn());
    }

    private ShellForm toForm(SeaShell entity) {
        Beach beach = entity.getBeach();
        return new ShellForm(
            entity.getId(),
            entity.getVersion(),
            entity.getSpecies(),
            entity.getColor(),
            entity.getSize(),
            new BeachOption(beach.getId(), beach.getName()),
            entity.getDiscoveredOn());
    }
}