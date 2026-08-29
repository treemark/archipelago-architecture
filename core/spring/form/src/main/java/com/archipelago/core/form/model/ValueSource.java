package com.archipelago.core.form.model;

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
 */
public sealed interface ValueSource
        permits ValueSource.FreeValue,
                ValueSource.FixedValueList,
                ValueSource.ServerValueList,
                ValueSource.EndpointValue {

    /**
     * The wire discriminator. One of {@code "free"},
     * {@code "fixed"}, {@code "list"}, {@code "endpoint"}.
     */
    String kind();

    /**
     * No source — the user types whatever the field's
     * {@code dataType} allows (possibly constrained by
     * {@link Constraints}). Pairs with every {@link DataTypes}
     * value.
     */
    record FreeValue() implements ValueSource {
        @Override public String kind() { return "free"; }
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
    record FixedValueList(List<NamedValue> values) implements ValueSource {
        public FixedValueList {
            if (values == null || values.isEmpty()) {
                throw new IllegalArgumentException(
                    "FixedValueList.values must be non-empty");
            }
        }
        @Override public String kind() { return "fixed"; }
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
    record ServerValueList(List<NamedValue> values) implements ValueSource {
        public ServerValueList {
            if (values == null || values.isEmpty()) {
                throw new IllegalArgumentException(
                    "ServerValueList.values must be non-empty");
            }
        }
        @Override public String kind() { return "list"; }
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
            String endpoint,
            String valueField,
            String labelField,
            int minQueryLength,
            int debounceMs) implements ValueSource {
        @Override public String kind() { return "endpoint"; }
    }
}
