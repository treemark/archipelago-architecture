package com.archipelago.core.form.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.List;

/**
 * Where the valid values for a {@link FormFieldDefinition} come
 * from. The framework owns four shapes; consumers may register
 * a renderer for any of them plus a {@code ui} payload, but
 * cannot add a fifth shape — adding one would be a framework
 * change with its own design review. See the class Javadoc on
 * {@link FormFieldDefinition} for how {@code dataType},
 * {@code valueSource}, {@code cardinality}, and {@code ui}
 * compose.
 *
 * <p>Each subtype's {@link #kind()} is the JSON discriminator
 * the OpenAPI generator emits, so the React side can dispatch
 * on it without importing this Java type.
 *
 * <h2>Wire discriminator</h2>
 *
 * <p>The sealed interface is annotated with
 * {@link JsonTypeInfo @JsonTypeInfo(use = NAME, property = "kind",
 * visible = true)} so Jackson writes the subtype's
 * {@link #kind()} as a top-level {@code "kind"} property on
 * every serialised {@code ValueSource}. The
 * {@link JsonSubTypes @JsonSubTypes} mapping names each subtype
 * by its discriminator value (the same string each record's
 * {@link #kind()} returns), so the on-wire shape is a
 * discriminated union: the four records share the
 * {@code "kind"} property and add their own subtype-specific
 * fields. The {@code visible = true} flag is required so the
 * {@code "kind"} property is also present in the serialised
 * JSON (otherwise Jackson would only use it for dispatch and
 * drop it from the output, breaking the React-side
 * type-narrowing the {@code core/react/form} registry relies
 * on).
 *
 * <p>The four closed subtypes are framework-defined; adding
 * a fifth is a framework change with its own design review.
 * Consumers extend along {@code dataType} (a string they
 * pick) and {@code ui} (an opaque map), not along the
 * {@code ValueSource} union.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "kind", visible = true)
@JsonSubTypes({
    @JsonSubTypes.Type(value = ValueSource.FreeValue.class,        name = "free"),
    @JsonSubTypes.Type(value = ValueSource.FixedValueList.class,   name = "fixed"),
    @JsonSubTypes.Type(value = ValueSource.ServerValueList.class,  name = "list"),
    @JsonSubTypes.Type(value = ValueSource.EndpointValue.class,    name = "endpoint"),
})
public sealed interface ValueSource
        permits ValueSource.FreeValue,
                ValueSource.FixedValueList,
                ValueSource.ServerValueList,
                ValueSource.EndpointValue {

    /**
     * No source — the user types whatever the field's
     * {@code dataType} allows (possibly constrained by
     * {@link Constraints}). Pairs with every {@link DataTypes}
     * value.
     *
     * <p>The {@code kind} component is the wire discriminator;
     * the {@code @JsonTypeInfo} on {@link ValueSource} reads
     * its value to dispatch the subtype. It is also a record
     * component so Jackson writes it as a top-level
     * {@code "kind"} JSON property on the serialised
     * {@code FreeValue} ({@code visible = true} +
     * {@code @JsonSubTypes} together produce the
     * discriminated-union shape).
     */
    record FreeValue(String kind) implements ValueSource {
        public FreeValue {
            if (!"free".equals(kind)) {
                throw new IllegalArgumentException(
                    "FreeValue.kind must be \"free\"; was: " + kind);
            }
        }
    }

    /**
     * A fixed, server-known list baked into the metadata
     * response. Bounded; small; known at server start time.
     * Pairs with {@link DataTypes#STRING} (today's {@code ENUM})
     * or {@link DataTypes#REFERENCE}.
     *
     * <p>Used for Java enums, compile-time constant option sets,
     * and any other source where the BFF can produce the
     * complete list at metadata time.
     */
    record FixedValueList(String kind, List<NamedValue> values) implements ValueSource {
        public FixedValueList {
            if (!"fixed".equals(kind)) {
                throw new IllegalArgumentException(
                    "FixedValueList.kind must be \"fixed\"; was: " + kind);
            }
            if (values == null || values.isEmpty()) {
                throw new IllegalArgumentException(
                    "FixedValueList.values must be non-empty");
            }
        }
    }

    /**
     * A server-supplied list baked into the metadata response.
     * Same wire shape as {@link FixedValueList} — the
     * difference is provenance: a {@code ServerValueList} is
     * computed at metadata time from a DB lookup table, a
     * per-tenant option set, a locale-aware label source, or
     * any other dynamic-but-bounded source the BFF wants to
     * expose. The React side cannot tell it apart from a
     * {@link FixedValueList}; the discriminator is the
     * BFF's diagnostic.
     */
    record ServerValueList(String kind, List<NamedValue> values) implements ValueSource {
        public ServerValueList {
            if (!"list".equals(kind)) {
                throw new IllegalArgumentException(
                    "ServerValueList.kind must be \"list\"; was: " + kind);
            }
            if (values == null || values.isEmpty()) {
                throw new IllegalArgumentException(
                    "ServerValueList.values must be non-empty");
            }
        }
    }

    /**
     * A live endpoint the React side fetches as the user
     * types. Pairs with {@link DataTypes#REFERENCE}. The
     * endpoint's response shape is a JSON array of objects
     * whose property names match {@code valueField} and
     * {@code labelField}; the framework does not constrain
     * what other properties the response carries (a
     * consumer may return the full projection).
     *
     * @param kind the wire discriminator; always
     *             {@code "endpoint"}. The compact constructor
     *             asserts this so a caller that tries to
     *             construct an {@code EndpointValue} with a
     *             different kind fails at construction time.
     * @param endpoint the URL the React library calls with
     *                 a {@code query} query parameter.
     * @param valueField the property on each response item
     *                   that holds the value submitted with
     *                   the form (typically {@code "id"}).
     * @param labelField the property on each response item
     *                   that holds the display label
     *                   (typically {@code "name"}).
     * @param minQueryLength the minimum query length before
     *                       the library fires a fetch. A
     *                       value of {@code 0} means "fetch
     *                       on focus with an empty query"
     *                       (rarely useful; usually 2 or 3).
     * @param debounceMs the debounce window for keystrokes,
     *                   in milliseconds. The library
     *                   coalesces rapid changes into a
     *                   single fetch after this delay.
     */
    record EndpointValue(
            String kind,
            String endpoint,
            String valueField,
            String labelField,
            int minQueryLength,
            int debounceMs) implements ValueSource {
        public EndpointValue {
            if (!"endpoint".equals(kind)) {
                throw new IllegalArgumentException(
                    "EndpointValue.kind must be \"endpoint\"; was: " + kind);
            }
        }
    }
}
