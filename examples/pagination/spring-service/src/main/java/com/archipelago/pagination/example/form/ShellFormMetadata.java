package com.archipelago.pagination.example.form;

import com.archipelago.core.form.model.FormDefinition;
import com.archipelago.core.form.model.FormFieldDefinition;
import com.archipelago.core.form.model.FormFieldDefinition.CustomTypeConfig;
import com.archipelago.core.form.model.FormFieldDefinition.EnumOption;
import com.archipelago.core.form.model.FormFieldDefinition.TypeAheadConfig;
import com.archipelago.core.form.model.FormFieldType;
import com.archipelago.pagination.example.domain.Size;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-resource form metadata for {@code seashell}.
 * Returned by {@code GET /api/seashell/form/meta} as a
 * {@link FormDefinition}; consumed by the
 * {@code core/react/form} library's {@code <FormField>}
 * dispatcher to pick which MUI primitive to render.
 *
 * <p>One entry per {@link ShellForm} field, keyed by JSON
 * property name. Insertion order is preserved (a
 * {@link LinkedHashMap}) so the React side renders in a
 * stable visual order matching the form DTO's declaration
 * order.
 *
 * <p>Static field, not a Spring bean: the metadata is
 * pure data with no runtime collaborators. A future
 * session that grows the metadata (per-tenant options,
 * locale-aware labels) can promote this to a Spring bean
 * with caching; the public method signature stays the
 * same.
 *
 * <p>The {@code species} field carries a {@code customType}
 * payload as a documentation example of the framework's
 * custom-type extension point. The species field's
 * standard {@code TEXT} constraints (maxLength 80) are
 * still present; a real consumer that wanted a
 * custom-type renderer would register one in the React
 * side's renderer registry. With no registered renderer
 * the dispatcher falls through to the standard
 * {@code TEXT} renderer.
 */
public final class ShellFormMetadata {

    private ShellFormMetadata() {
    }

    public static final FormDefinition<ShellForm> DEFINITION = build();

    private static FormDefinition<ShellForm> build() {
        Map<String, FormFieldDefinition> fields = new LinkedHashMap<>();

        // id, version — server-assigned; required: false so
        // the library doesn't render a required-asterisk on
        // a field the user never edits.
        fields.put("id", new FormFieldDefinition(
            FormFieldType.TEXT, false, "ID", null,
            null, null, null, null, null, null, null));
        fields.put("version", new FormFieldDefinition(
            FormFieldType.TEXT, false, "Version", null,
            null, null, null, null, null, null, null));

        // species — free text, max 80 chars to match the
        // sea_shell.species column. The customType is a
        // documentation example of the framework's
        // custom-type extension point; the real renderer is
        // the standard <TextField>.
        fields.put("species", new FormFieldDefinition(
            FormFieldType.TEXT, true, "Species", "e.g. Conus magus",
            80, null, null, null, null, null,
            new CustomTypeConfig(
                "RICH_TEXT_FOR_SPECIES_NAME",
                Map.of("format", "binomial-nomenclature"))));

        // color — free text, max 40 chars.
        fields.put("color", new FormFieldDefinition(
            FormFieldType.TEXT, true, "Color", null,
            40, null, null, null, null, null, null));

        // size — ENUM. enumValues are the three Size enum
        // members; order is the enum's displayOrder field
        // (10/20/30 with gaps for future sizes).
        fields.put("size", new FormFieldDefinition(
            FormFieldType.ENUM, true, "Size", null,
            null, null, null, null,
            List.of(
                new EnumOption(Size.SMALL.name(),  "Small",  Size.SMALL.displayOrder()),
                new EnumOption(Size.MEDIUM.name(), "Medium", Size.MEDIUM.displayOrder()),
                new EnumOption(Size.LARGE.name(),  "Large",  Size.LARGE.displayOrder())),
            null, null));

        // beach — TYPE_AHEAD. The endpoint is on the same
        // controller under the /api/seashell/form prefix.
        // minQueryLength=2 + debounceMs=250 are the
        // framework's documented defaults for type-aheads
        // against a small (~10 row) reference dataset.
        fields.put("beach", new FormFieldDefinition(
            FormFieldType.TYPE_AHEAD, true, "Beach",
            "Type at least 2 characters",
            null, null, null, null, null,
            new TypeAheadConfig(
                "/api/seashell/form/type-ahead",
                "id", "name", 2, 250),
            null));

        // discoveredOn — DATE. No additional constraints;
        // @PastOrPresent is a server-side Jakarta rule and
        // is enforced by FormExceptionHandler, not by the
        // metadata.
        fields.put("discoveredOn", new FormFieldDefinition(
            FormFieldType.DATE, true, "Discovered on", null,
            null, null, null, null, null, null, null));

        return new FormDefinition<>(fields);
    }
}