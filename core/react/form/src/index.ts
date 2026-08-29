// index.ts — the public surface of the `core/react/form`
// library.
//
// Exposes:
//   * Wire types (mirrored from the BFF's model classes, see
//     `src/types.ts`).
//   * The renderer registry (the lookup key, the registry type,
//     the `getRenderer` / `registerRenderer` / `rendererKeyFor`
//     helpers, and the `createDefaultRegistry` builder).
//   * The per-field renderer primitives (one per
//     `(dataType, valueSourceKind, cardinality)` tuple the
//     framework covers).
//   * The per-field dispatcher (`<FormField>`).
//   * The type-ahead fetcher contract (the only place the
//     library reaches outside itself for data).
//
// What is NOT in this public surface (and why):
//   * A `<Form>` RHF wrapper. Substantial component with its
//     own design surface (state ownership, live-validate vs.
//     submit-validate dispatch, server-error mapping, conflict
//     dialog). A follow-up session will land it. The registry
//     + dispatcher are the right atomic unit first.
//   * A `useTypeAhead` hook. The `TypeAheadField` component
//     owns the debounce + fetch internally.
//   * The OpenAPI SDK wiring. The library is generator-agnostic.

import type { RendererRegistry } from './rendererRegistry';
import { registerRenderer } from './rendererRegistry';
import { TextField } from './renderers/TextField';
import { BooleanField } from './renderers/BooleanField';
import { SelectField } from './renderers/SelectField';
import { MultiSelectField } from './renderers/MultiSelectField';
import { TypeAheadField } from './renderers/TypeAheadField';

export type {
    DataType,
    ValueSourceKind,
    Cardinality,
    NamedValue,
    Constraints,
    FreeValue,
    FixedValueList,
    ServerValueList,
    EndpointValue,
    ValueSource,
    UiHints,
    FormFieldDefinition,
    FormDefinition,
    FieldError,
    FormErrorResponse,
    FormConflictErrorResponse,
} from './types';

export type {
    RendererKey,
    FieldRendererProps,
    FieldRenderer,
    RendererRegistry,
} from './rendererRegistry';
export {
    rendererKeyString,
    rendererKeyFor,
    getRenderer,
    registerRenderer,
    readControl,
    isValueSourceKind,
} from './rendererRegistry';

export type {
    TypeAheadOption,
    FetchTypeAhead,
    FetchTypeAheadFor,
} from './renderers/TypeAheadField';
export { TypeAheadField } from './renderers/TypeAheadField';
export { TextField } from './renderers/TextField';
export { BooleanField } from './renderers/BooleanField';
export { SelectField } from './renderers/SelectField';
export { MultiSelectField } from './renderers/MultiSelectField';

export { FormField } from './FormField';
export type { FormFieldProps } from './FormField';


/**
 * Build the default renderer registry — the eleven common
 * `(dataType, valueSourceKind, cardinality)` tuples the
 * framework ships renderers for. Consumers extend this
 * registry with `registerRenderer` (see
 * `dev-log/forms/2026-08-29-react-renderer-registry.md` for
 * the extension path examples).
 *
 * The eleven entries are:
 *   * string × free × single
 *   * string × fixed × single
 *   * string × list × single
 *   * string × fixed × multiple
 *   * string × list × multiple
 *   * number × free × single
 *   * number × free × multiple
 *   * boolean × free × single
 *   * boolean × free × multiple
 *   * date × free × single
 *   * reference × endpoint × single
 *   * reference × endpoint × multiple
 *
 * The framework does not ship renderers for combinations that
 * are not meaningful (e.g. `number × fixed`, `date × endpoint`)
 * or that are currently unimplemented (a `boolean × fixed`
 * chip-group, a `reference × endpoint × multiple` chip
 * editor). A consumer that needs one registers a custom
 * renderer via the `ui["control"]` extension path.
 */
export function createDefaultRegistry(): RendererRegistry {
    const registry: RendererRegistry = new Map();

    // string, free, single — the default text input.
    registerRenderer(registry, {
        dataType: 'string',
        valueSourceKind: 'free',
        cardinality: 'single',
    }, TextField);

    // number, free, single — the numeric input.
    registerRenderer(registry, {
        dataType: 'number',
        valueSourceKind: 'free',
        cardinality: 'single',
    }, TextField);

    // date, free, single — the native date input.
    registerRenderer(registry, {
        dataType: 'date',
        valueSourceKind: 'free',
        cardinality: 'single',
    }, TextField);

    // boolean, free, single — the MUI Switch.
    registerRenderer(registry, {
        dataType: 'boolean',
        valueSourceKind: 'free',
        cardinality: 'single',
    }, BooleanField);

    // string, fixed, single — the dropdown (default for ENUM).
    registerRenderer(registry, {
        dataType: 'string',
        valueSourceKind: 'fixed',
        cardinality: 'single',
    }, SelectField);

    // string, list, single — same as `fixed` (the wire shape
    // is identical; the discriminator is the BFF's diagnostic).
    registerRenderer(registry, {
        dataType: 'string',
        valueSourceKind: 'list',
        cardinality: 'single',
    }, SelectField);

    // string, fixed, multiple — the multi-select.
    registerRenderer(registry, {
        dataType: 'string',
        valueSourceKind: 'fixed',
        cardinality: 'multiple',
    }, MultiSelectField);

    // string, list, multiple — same as `fixed × multiple`.
    registerRenderer(registry, {
        dataType: 'string',
        valueSourceKind: 'list',
        cardinality: 'multiple',
    }, MultiSelectField);

    // number, free, multiple — multi-number input. A future
    // session can register a chip-group variant; today this
    // delegates to the same TextField.
    registerRenderer(registry, {
        dataType: 'number',
        valueSourceKind: 'free',
        cardinality: 'multiple',
    }, TextField);

    // boolean, free, multiple — a future session can register
    // a checkbox-group renderer; today this delegates to
    // BooleanField.
    registerRenderer(registry, {
        dataType: 'boolean',
        valueSourceKind: 'free',
        cardinality: 'multiple',
    }, BooleanField);

    // reference, endpoint, single — the type-ahead Autocomplete.
    registerRenderer(registry, {
        dataType: 'reference',
        valueSourceKind: 'endpoint',
        cardinality: 'single',
    }, TypeAheadField);

    // reference, endpoint, multiple — multi-reference
    // type-ahead. Same renderer as the single case today.
    registerRenderer(registry, {
        dataType: 'reference',
        valueSourceKind: 'endpoint',
        cardinality: 'multiple',
    }, TypeAheadField);

    return registry;
}


