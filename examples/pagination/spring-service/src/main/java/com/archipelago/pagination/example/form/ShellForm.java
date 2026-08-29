package com.archipelago.pagination.example.form;

import com.archipelago.core.form.FormVersioned;
import com.archipelago.pagination.example.domain.Size;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;

import java.time.LocalDate;
import java.util.UUID;

/**
 * The form DTO for the {@code seashell} resource. Backs
 * the {@link com.archipelago.pagination.example.domain.SeaShell}
 * entity in CRUD; carries Jakarta Bean Validation
 * annotations for the four CRUD endpoints and a separate
 * {@code validate} endpoint that runs the framework's
 * {@link com.archipelago.core.form.exception.FormExceptionHandler}
 * on submission.
 *
 * <h2>Field-by-field rationale</h2>
 *
 * <ul>
 *   <li>{@code id} / {@code version} — server-assigned.
 *       Carried on every edit so the optimistic-locking
 *       round-trip can fire. The React side treats them
 *       as read-only. They are <b>not</b>
 *       {@code @NotNull}-annotated because they are
 *       {@code null} on the create path; the framework
 *       generates the values on the way in and echoes
 *       them on the way out.</li>
 *   <li>{@code species} / {@code color} — free text with
 *       a length cap matching the database column. The
 *       {@code @Size} annotation is the Jakarta Bean
 *       Validation one (used via FQN to avoid a name
 *       clash with the {@link Size} enum).</li>
 *   <li>{@code size} — the {@link Size} enum. The metadata
 *       declares {@code ENUM} with the three option
 *       entries; the React library renders a {@code <Select>}.</li>
 *   <li>{@code beach} — a {@link BeachOption} (the
 *       type-ahead projection, not the JPA association).
 *       The metadata declares {@code TYPE_AHEAD}; the
 *       React library fetches from
 *       {@code /api/seashell/form/type-ahead}.</li>
 *   <li>{@code discoveredOn} — an ISO-8601 date.
 *       {@code @PastOrPresent} so a future-dated shell
 *       is a 400, not a 500.</li>
 * </ul>
 *
 * <h2>Why the DTO carries a {@link BeachOption}, not a
 * {@code Beach}</h2>
 *
 * <p>The form DTO is the wire shape, not the entity. The
 * entity's {@code beach} field is a JPA {@code @ManyToOne}
 * to a managed {@code Beach} row; the form DTO's
 * {@code beach} field is the user's pick — a
 * {@code {id, name}} pair the BFF can map back to the
 * row by {@code id}. The full {@code Beach} (with
 * {@code region}, {@code version}, auditing timestamps,
 * ...) never crosses the form DTO boundary.
 */
public record ShellForm(
        UUID id,
        UUID version,

        @NotBlank
        @jakarta.validation.constraints.Size(max = 80)
        String species,

        @NotBlank
        @jakarta.validation.constraints.Size(max = 40)
        String color,

        @NotNull
        Size size,

        @NotNull
        BeachOption beach,

        @NotNull
        @PastOrPresent
        LocalDate discoveredOn
) implements FormVersioned {

    // FormVersioned contract. Records don't generate
    // getVersion()/setVersion(UUID) by default — the
    // accessor is `version()` and there's no mutator
    // (records are immutable). The service tier calls
    // setVersion on the create path to echo the
    // server-assigned version back to the React side as
    // the prefill for the next edit; the update path's
    // version copy is done on the entity, not the form.
    @Override
    public UUID getVersion() {
        return version;
    }

    @Override
    public void setVersion(UUID newVersion) {
        // Records are immutable; this is a no-op. The
        // service tier does the version round-trip via
        // the entity on update. On create, the service
        // builds a new ShellForm carrying the
        // server-assigned version via the canonical
        // constructor; this method is here to satisfy
        // the FormVersioned contract only.
        throw new UnsupportedOperationException(
            "ShellForm is a record; create a new instance via"
                + " the canonical constructor to change the version."
                + " The service tier does this on the create path.");
    }
}