package com.archipelago.core.form.model;

import java.util.Map;

/**
 * The per-resource form metadata returned by
 * {@code GET /api/<resource>/meta}. Carries one
 * {@link FormFieldDefinition} per field in the form DTO, keyed
 * by the field's JSON property name.
 *
 * <p>Generic on the form DTO type so consumers can write
 * {@code FormDefinition<ShellForm>} and get type-safe
 * {@code .fields()} access. The runtime contents are still a
 * {@code Map<String, FormFieldDefinition>} — the type parameter
 * is for the consumer's compile-time benefit, not for the wire
 * shape.
 *
 * <p>Wire shape (returned by the BFF):
 * <pre>{@code
 * {
 *   "fields": {
 *     "species": {
 *       "dataType": "string",
 *       "valueSource": { "kind": "free" },
 *       "cardinality": "single",
 *       "required": true,
 *       "label": "Species",
 *       "placeholder": "e.g. Conus magus",
 *       "constraints": { "maxLength": 80 }
 *     },
 *     "size": {
 *       "dataType": "string",
 *       "valueSource": {
 *         "kind": "fixed",
 *         "values": [
 *           { "value": "SMALL",  "label": "Small",  "order": 10 },
 *           { "value": "MEDIUM", "label": "Medium", "order": 20 },
 *           { "value": "LARGE",  "label": "Large",  "order": 30 }
 *         ]
 *       },
 *       "cardinality": "single",
 *       "required": true,
 *       "label": "Size"
 *     },
 *     "beach": {
 *       "dataType": "reference",
 *       "valueSource": {
 *         "kind": "endpoint",
 *         "endpoint": "/api/seashell/form/type-ahead",
 *         "valueField": "id",
 *         "labelField": "name",
 *         "minQueryLength": 2,
 *         "debounceMs": 250
 *       },
 *       "cardinality": "single",
 *       "required": true,
 *       "label": "Beach"
 *     }
 *   }
 * }
 * }</pre>
 *
 * <p>The wire format drops null properties (Jackson's default).
 *
 * @param <F> the form DTO type. The framework never reflects on
 *            {@code F}; the type parameter is purely for
 *            consumer-side type safety.
 * @param fields the per-field metadata, keyed by JSON
 *               property name. Every field in the form DTO
 *               must have a corresponding entry; the
 *               framework does not enforce this on the wire
 *               (the OpenAPI generator's `required` list
 *               handles the field-existence check at
 *               compile time on the consumer side).
 */
public record FormDefinition<F>(Map<String, FormFieldDefinition> fields) {
}
