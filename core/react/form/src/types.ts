// types.ts — wire types for the `core/react/form` library.
//
// These types are deliberately duplicated from the generated
// `types.gen.ts` shape that the openapi generator emits from the BFF's
// `core/spring/form` model classes (see `core/spring/form/src/main/java/
// com/archipelago/core/form/model/`). The duplication is intentional —
// the library is generator-agnostic by design and must NOT import from
// any consumer's generated SDK. Field names, optionality, and the
// `valueSource.kind` string-literal discriminator are kept verbatim so
// a consumer whose generated types come from the same generator can
// pass them directly to the library without a cast.
//
// The rationale mirrors `core/react/pagination/src/adapter.ts` lines
// 1-13 (the pagination lib's "generator-agnostic by design" comment).

/**
 * The framework's known `dataType` values. The `dataType` field on
 * `FormFieldDefinition` is a `string` on the wire — see the Java
 * `DataTypes` class Javadoc for why — and this union is the
 * authoritative list of values the library's default renderers
 * know how to handle. Consumers may use any other string provided
 * they register a renderer for the resulting
 * `(dataType, valueSource.kind, cardinality, ui["control"])` tuple.
 *
 * Wire values are lowercase to match JSON Schema conventions
 * (string, number, boolean, date) and the Java `DataTypes`
 * constants verbatim.
 *
 * The `time` and `datetime` values mirror the HTML native pickers
 * (`<input type="time">` / `<input type="datetime-local">`) and
 * carry no timezone information. See the Java `DataTypes` class
 * Javadoc for the timezone caveat and the recommended consumer
 * pattern for tz-aware fields (model as `string` with a `pattern`
 * constraint and register a custom renderer).
 */
export type DataType =
    | 'string'
    | 'number'
    | 'integer'
    | 'boolean'
    | 'date'
    | 'time'
    | 'datetime'
    | 'reference';

/**
 * The `valueSource.kind` discriminator. One of the three framework-owned
 * value-source shapes (see Java `ValueSource` Javadoc). Adding a fourth
 * is a framework change; consumers extend along `dataType` (a string
 * they pick) and `ui` (an opaque map), not along the `ValueSource`
 * union.
 */
export type ValueSourceKind = 'free' | 'list' | 'endpoint';

/** How many values a field carries. Uniform across all `DataType` values. */
export type Cardinality = 'single' | 'multiple';

/**
 * A single option in a server-supplied value list. The
 * framework's wire shape for an option: `{value, label, order?}`.
 * Mirrors the Java `NamedValue` record verbatim.
 *
 * The `value` field is opaque to the framework. The `label` is what
 * the UI shows. `order` is the display order; ties break arbitrarily.
 */
export interface NamedValue {
    value: string;
    label: string;
    order?: number;
}

/**
 * Per-field validation constraints the framework knows about. Every
 * field is nullable; the framework's server-side validator applies
 * the constraint that matches the field's `DataType` and ignores the
 * rest. Mirrors the Java `Constraints` record verbatim.
 */
export interface Constraints {
    maxLength?: number;
    min?: number;
    max?: number;
    integer?: boolean;
    pattern?: string;
}

/**
 * The "no source" value source. The user types whatever the field's
 * `dataType` allows (possibly constrained by `Constraints`). Pairs
 * with every `DataType` value.
 */
export interface FreeValue {
    kind: 'free';
}

/**
 * A server-supplied list of values baked into the metadata
 * response. The single framework-owned shape for a bounded
 * option list; the BFF populates this list at metadata time
 * from any source it chooses (a Java enum, a DB lookup, a
 * per-tenant option set, a locale-aware label source, etc.).
 * The list is required to be non-empty.
 */
export interface ServerValueList {
    kind: 'list';
    values: NamedValue[];
}

/**
 * A live endpoint the React side fetches as the user types. Pairs
 * with `DataType.Reference`. The endpoint's response shape is a JSON
 * array of objects whose property names match `valueField` and
 * `labelField`; the framework does not constrain what other
 * properties the response carries.
 */
export interface EndpointValue {
    kind: 'endpoint';
    endpoint: string;
    valueField: string;
    labelField: string;
    minQueryLength: number;
    debounceMs: number;
}

/** Discriminated union of the three framework-owned value sources. */
export type ValueSource = FreeValue | ServerValueList | EndpointValue;

/**
 * The `ui` payload on a `FormFieldDefinition`. Opaque to the
 * framework; the library passes it to the renderer, the renderer
 * reads the keys it cares about and ignores the rest. The
 * convention is one entry per renderer discriminator key (e.g.
 * `{"control": "radio"}` for the radio-vs-select case).
 */
export type UiHints = Record<string, unknown>;

/**
 * Per-field metadata. Mirrors the Java `FormFieldDefinition` record
 * verbatim. The four orthogonal axes (`dataType`, `valueSource`,
 * `cardinality`, `ui`) compose without constraint; any
 * `(dataType, valueSource.kind, cardinality, ui)` tuple the consumer
 * registers a renderer for is valid.
 */
export interface FormFieldDefinition {
    /** The wire shape of the value. One of `DataType` or a consumer-defined string. */
    dataType: string;
    /** Where the field's valid values come from. A `ValueSource`. */
    valueSource: ValueSource;
    /** How many values the field carries. Defaults to `'single'` on the server. */
    cardinality?: Cardinality;
    /** Whether the field is required. Drives the UI's required-asterisk rendering. */
    required: boolean;
    /** Optional human-readable label. When absent, the library falls back to a title-cased field name. */
    label?: string;
    /** Optional placeholder text for empty inputs. */
    placeholder?: string;
    /** Type-appropriate validation constraints. */
    constraints?: Constraints;
    /** Opaque consumer-defined hints passed to the renderer. */
    ui?: UiHints;
}

/**
 * The per-resource form metadata returned by
 * `GET /api/<resource>/meta`. Carries one `FormFieldDefinition`
 * per field in the form DTO, keyed by the field's JSON property
 * name. Mirrors the Java `FormDefinition<F>` record; the generic
 * `F` is purely for the consumer's compile-time benefit and has
 * no runtime representation in the wire shape.
 */
export interface FormDefinition<F = unknown> {
    fields: Record<string, FormFieldDefinition>;
}

/**
 * One per-field error. The framework's contract for routing an
 * error to the right input. Mirrors the Java `FieldError` record.
 */
export interface FieldError {
    field: string;
    code: string;
    message: string;
}

/**
 * The error envelope returned on a 400 (validation failure).
 * Mirrors the Java `FormErrorResponse` record verbatim.
 */
export interface FormErrorResponse {
    error: 'form_validation';
    message: string;
    timestamp: string;
    fieldErrors: FieldError[];
}

/**
 * The error envelope returned on a 409 (optimistic locking
 * failure). Mirrors the Java `FormConflictErrorResponse` record
 * verbatim.
 */
export interface FormConflictErrorResponse {
    error: 'form_conflict';
    message: string;
    timestamp: string;
    currentVersion?: string | null;
}

