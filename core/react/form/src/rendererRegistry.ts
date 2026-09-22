// rendererRegistry.ts — the per-field renderer registry.
//
// The registry is a `Map<RendererKey, FieldRenderer<…>>` keyed on
// four fields that describe a field:
//
//   * `dataType` — the wire shape of the value (string / number /
//     boolean / date / reference, or a consumer-defined string).
//   * `valueSourceKind` — the `ValueSource.kind` discriminator
//     (free / list / endpoint).
//   * `cardinality` — single or multiple.
//   * `control` — an optional string read from
//     `ui["control"]` that lets a consumer register a variant of
//     an existing renderer without forking it (e.g. "radio" vs.
//     the default "select" for a (string, list, single) field).
//
// The framework ships a default registry that covers the ten
// common `(dataType, valueSourceKind, cardinality)` tuples (the
// three framework-owned axes; `control` is a consumer extension).
// Consumers extend the registry in two ways:
//
//   1. Add a new `(dataType, valueSourceKind, cardinality, control)`
//      entry for a custom (dataType, valueSourceKind, cardinality)
//      tuple, or a `control` variant of an existing tuple.
//   2. Add a new `(dataType, valueSourceKind, cardinality)` entry
//      for a custom `dataType` (e.g. "rich-text" or "currency").
//
// Consumers cannot add a fourth `valueSourceKind` — that's a
// framework change with its own design review. See the Java
// `ValueSource` Javadoc for the rationale.
//
// Lookup order: the `getRenderer` function searches
// `(dataType, valueSourceKind, cardinality, control)` first, then
// `(dataType, valueSourceKind, cardinality)` with no control. The
// latter is the "default" entry for a tuple; the former is a
// consumer-registered variant. A miss (no entry either way) is a
// framework error and the dispatcher renders a fallback
// "no renderer registered" message — consumers should not ship a
// field whose tuple is unmapped.
//
// Why a `Map` and not a React context: the registry is constructed
// once at app boot and passed to the `<FormField>` dispatcher as a
// prop. A context indirection is unnecessary complexity for a value
// that does not change at runtime.

import type {
    Cardinality,
    FormFieldDefinition,
    ValueSource,
    ValueSourceKind,
} from './types';

/** The lookup key for a renderer. */
export interface RendererKey {
    /** The wire shape. */
    dataType: string;
    /** The value-source discriminator. */
    valueSourceKind: ValueSourceKind;
    /** The cardinality. */
    cardinality: Cardinality;
    /**
     * Optional consumer-defined control discriminator (e.g. "radio"
     * vs. the default "select" for a (string, list, single)
     * field). Read from `ui["control"]`. Absent entries are
     * matched by the `(dataType, valueSourceKind, cardinality)`
     * default-key lookup.
     */
    control?: string;
}

/** A key without the `control` field — the default for a tuple. */
type DefaultKey = Omit<RendererKey, 'control'>;

/**
 * The props a field renderer receives. The renderer is
 * deliberately thin: it receives the value and an `onChange`
 * callback (the same shape `react-hook-form`'s `Controller`
 * passes through), the field metadata, and a per-field error
 * string (already mapped from the server's `FieldError` list
 * by the dispatcher's parent). The renderer renders one MUI
 * primitive.
 */
export interface FieldRendererProps {
    /** The field's current value. `unknown` because the renderer is generic over the dataType. */
    value: unknown;
    /** Called by the renderer on every change. The renderer is responsible for parsing (e.g. string → number for `dataType: "number"`). */
    onChange: (value: unknown) => void;
    /** The full per-field metadata. The renderer reads what it cares about. */
    definition: FormFieldDefinition;
    /** The field name (the key in `FormDefinition.fields`). */
    name: string;
    /** Whether the field is disabled (e.g. read-only `id` and `version` fields). */
    disabled?: boolean;
    /** The server-side error message for this field, if any. */
    error?: string;
}

/** A field renderer. A React component that renders one MUI primitive. */
export type FieldRenderer = React.ComponentType<FieldRendererProps>;

/** The registry. A `Map` for O(1) lookup. */
export type RendererRegistry = Map<string, FieldRenderer>;

/** Build a deterministic string key for a `RendererKey`. */
export function rendererKeyString(key: RendererKey): string {
    const c = key.control ?? '';
    return `${key.dataType}|${key.valueSourceKind}|${key.cardinality}|${c}`;
}

/** Build a string key for the default (no-control) lookup. */
function defaultKeyString(key: DefaultKey): string {
    return `${key.dataType}|${key.valueSourceKind}|${key.cardinality}|`;
}

/** Build a `DefaultKey` from a full `RendererKey` (drops `control`). */
function toDefaultKey(key: RendererKey): DefaultKey {
    return {
        dataType: key.dataType,
        valueSourceKind: key.valueSourceKind,
        cardinality: key.cardinality,
    };
}

/**
 * Read the `control` discriminator from a `FormFieldDefinition`'s
 * `ui` payload. Returns `undefined` when the field has no `ui`
 * map, the `ui` map is empty, or the `control` key is missing.
 * The library never reads any other `ui` key.
 */
export function readControl(definition: FormFieldDefinition): string | undefined {
    const ui = definition.ui;
    if (!ui) return undefined;
    const control = ui['control'];
    if (typeof control !== 'string' || control.length === 0) {
        return undefined;
    }
    return control;
}

/**
 * Compute the lookup `RendererKey` for a `FormFieldDefinition`.
 * The dispatcher calls this once per render; the result drives
 * the `getRenderer` lookup.
 *
 * <p>The {@code cardinality} value is expected to be lowercase
 * ({@code "single"} / {@code "multiple"}) on the wire — the
 * Java `Cardinality` enum's `@JsonValue` method emits lowercase
 * and `@JsonCreator` accepts both lowercase and legacy
 * uppercase input. If a consumer's BFF serialises a non-lowercase
 * cardinality the lookup misses the default registry; the
 * dispatcher surfaces a "no renderer registered" diagnostic.
 */
export function rendererKeyFor(definition: FormFieldDefinition): RendererKey {
    const valueSourceKind: ValueSourceKind = definition.valueSource.kind;
    const cardinality: Cardinality = definition.cardinality ?? 'single';
    const control = readControl(definition);
    const key: RendererKey = {
        dataType: definition.dataType,
        valueSourceKind,
        cardinality,
    };
    if (control !== undefined) {
        key.control = control;
    }
    return key;
}

/**
 * Look up a renderer for a `FormFieldDefinition`. Searches
 * `(dataType, valueSourceKind, cardinality, control)` first,
 * then `(dataType, valueSourceKind, cardinality)` for the
 * default. Returns `undefined` on a miss.
 */
export function getRenderer(
    registry: RendererRegistry,
    definition: FormFieldDefinition
): FieldRenderer | undefined {
    const key = rendererKeyFor(definition);
    // Pass 1: exact match including `control` (if any).
    const exact = registry.get(rendererKeyString(key));
    if (exact) return exact;
    // Pass 2: default key (no control). The default-key lookup
    // is what the framework's shipped renderers register against.
    if (key.control !== undefined) {
        const fallback = registry.get(defaultKeyString(toDefaultKey(key)));
        if (fallback) return fallback;
    }
    return undefined;
}

/**
 * Add or replace a renderer for a `(dataType, valueSourceKind,
 * cardinality, control)` tuple. Returns the same registry for
 * chaining. The `control` field is optional; omit it (or pass
 * `undefined`) to register the default for a tuple.
 *
 * This is the public registration surface for both the
 * framework's default registry and consumer extensions.
 */
export function registerRenderer(
    registry: RendererRegistry,
    key: RendererKey,
    renderer: FieldRenderer
): RendererRegistry {
    registry.set(rendererKeyString(key), renderer);
    return registry;
}

/** A small type guard for the `ValueSource` kind discriminator. */
export function isValueSourceKind(value: ValueSource): value is ValueSource & { kind: ValueSourceKind } {
    return (
        value.kind === 'free' ||
        value.kind === 'list' ||
        value.kind === 'endpoint'
    );
}

