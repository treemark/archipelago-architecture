package com.archipelago.pagination.example.form;

import com.archipelago.core.form.model.Cardinality;
import com.archipelago.core.form.model.Constraints;
import com.archipelago.core.form.model.DataTypes;
import com.archipelago.core.form.model.FormDefinition;
import com.archipelago.core.form.model.FormFieldDefinition;
import com.archipelago.core.form.model.NamedValue;
import com.archipelago.core.form.model.ValueSource;
import com.archipelago.pagination.example.domain.Size;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-resource form metadata for {@code seashell}.
 * Returned by {@code GET /api/seashell/form/meta} as a
 * {@link FormDefinition}; consumed by the
 * {@code core/react/form} library's renderer registry to
 * pick which MUI primitive to render.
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
 * <p>Each field's metadata is a
 * {@code (dataType, valueSource, cardinality, ui)} tuple
 * — see {@link FormFieldDefinition}'s Javadoc for the
 * four-orthogonal-axes model. The {@code species} field
 * carries a {@code ui} payload of
 * {@code {"format": "binomial-nomenclature"}} as a
 * documentation example of the consumer's extension path:
 * a renderer that recognises the {@code format} key can
 * render a biology-aware input, and without one the
 * framework's default text renderer applies.
 */
public final class ShellFormMetadata {

    private ShellFormMetadata() {
    }

    public static final FormDefinition<ShellForm> DEFINITION = build();

    private static FormDefinition<ShellForm> build() {
        Map<String, FormFieldDefinition> fields = new LinkedHashMap<>();

        // id, version — server-assigned; required: false so
        // the library doesn't render a required-asterisk on
        // a field the user never edits. Single free string.
        fields.put("id", new FormFieldDefinition(
            DataTypes.STRING, new ValueSource.FreeValue("free"),
            Cardinality.SINGLE, false, "ID", null,
            null, null));
        fields.put("version", new FormFieldDefinition(
            DataTypes.STRING, new ValueSource.FreeValue("free"),
            Cardinality.SINGLE, false, "Version", null,
            null, null));

        // species — free string, max 80 chars. The ui
        // payload is a documentation example of the
        // consumer's extension path; a renderer that
        // recognises the "format" key can render a
        // biology-aware input, and without one the
        // framework's default text renderer applies.
        fields.put("species", new FormFieldDefinition(
            DataTypes.STRING, new ValueSource.FreeValue("free"),
            Cardinality.SINGLE, true, "Species",
            "e.g. Conus magus",
            new Constraints(80, null, null, null, null),
            Map.of("format", "binomial-nomenclature")));

        // color — free string, max 40 chars.
        fields.put("color", new FormFieldDefinition(
            DataTypes.STRING, new ValueSource.FreeValue("free"),
            Cardinality.SINGLE, true, "Color", null,
            new Constraints(40, null, null, null, null),
            null));

        // size — ServerValueList. The Size enum is a
        // compile-time constant; the framework's only
        // bounded-list valueSource is ServerValueList, which
        // the BFF populates at metadata time from any source
        // it chooses (here, the Size enum). Order is the
        // enum's displayOrder field (10/20/30 with gaps for
        // future sizes). The framework's default renderer for
        // (string, list, single) is the MUI Select. A consumer
        // that prefers radio buttons would add ui: {"control":
        // "radio"} and register a RadioRenderer; the framework
        // itself never reads the ui key.
        //
        // NamedValue's positional constructor is
        // (String label, T value) — `label` is what the UI
        // displays, `value` is what the form submits. For an
        // enum-backed list the natural mapping is
        // `label = human-readable`, `value = enum.name()`:
        // the React <SelectField> renders `label` as the
        // menu item text and submits `value` (see
        // core/react/form/src/renderers/SelectField.tsx
        // lines 58-62). The reverse mapping
        // (`label = enum.name()`, `value = human-readable`)
        // would put the enum constant in the dropdown and
        // the human string in the submit payload — the BFF
        // would then reject the submit because the Size
        // enum only accepts "SMALL" / "MEDIUM" / "LARGE".
        fields.put("size", new FormFieldDefinition(
            DataTypes.STRING,
            new ValueSource.ServerValueList("list", List.of(
                new NamedValue<>("Small",  Size.SMALL.name()),
                new NamedValue<>("Medium", Size.MEDIUM.name()),
                new NamedValue<>("Large",  Size.LARGE.name()))),
            Cardinality.SINGLE, true, "Size", null,
            null, null));

        // beach — EndpointValue. The endpoint is on the
        // same controller under the /api/seashell/form
        // prefix. minQueryLength=2 + debounceMs=250 are the
        // framework's documented defaults for type-aheads
        // against a small (~10 row) reference dataset.
        fields.put("beach", new FormFieldDefinition(
            DataTypes.REFERENCE,
            new ValueSource.EndpointValue(
                "endpoint",
                "/api/seashell/form/type-ahead",
                "id", "name", 2, 250),
            Cardinality.SINGLE, true, "Beach",
            "Type at least 2 characters",
            null, null));

        // discoveredOn — DATE. No additional constraints;
        // @PastOrPresent is a server-side Jakarta rule and
        // is enforced by FormExceptionHandler, not by the
        // metadata.
        fields.put("discoveredOn", new FormFieldDefinition(
            DataTypes.DATE, new ValueSource.FreeValue("free"),
            Cardinality.SINGLE, true, "Discovered on", null,
            null, null));

        return new FormDefinition<>(fields);
    }
}
