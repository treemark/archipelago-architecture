// FormField.tsx — the per-field dispatcher.
//
// Looks up the right renderer in the supplied `RendererRegistry`
// for the supplied `FormFieldDefinition`, wraps it in the
// `react-hook-form` `Controller` so the renderer is value-state-
// agnostic, and renders the label + required-asterisk + error
// plumbing.
//
// The dispatcher is deliberately thin: it does not own any
// value-state. The renderer's `value` and `onChange` come from
// the `Controller` (a single `useFormContext` call). A future
// `<Form>` wrapper (Session 5 of the forms plan) provides the
// `FormProvider`; the dispatcher will work with any host that
// supplies a `useFormContext`.
//
// Renders the label, the required-asterisk, the placeholder,
// and the server-side error message. Server-side validation is
// the single source of truth; the dispatcher reads errors from
// RHF's `formState.errors[name]?.message`, which a future
// `mapServerErrorsToRfh` helper will populate from the BFF's
// `FormErrorResponse.fieldErrors` list.
//
// Falls back to a "no renderer registered" message when the
// `(dataType, valueSourceKind, cardinality, control)` lookup
// misses both the exact key and the default key. A consumer
// that ships an unmapped field is a programming error; the
// fallback is a development-friendly diagnostic, not a
// production code path.

import { useFormContext, Controller } from 'react-hook-form';
import type {
    FieldRenderer,
    FieldRendererProps,
    RendererRegistry,
} from './rendererRegistry';
import { getRenderer, rendererKeyFor } from './rendererRegistry';
import type { FormFieldDefinition } from './types';
import type { FetchTypeAheadFor } from './renderers/TypeAheadField';

export interface FormFieldProps {
    /** The field name (the key in `FormDefinition.fields`). */
    name: string;
    /** The per-field metadata. */
    definition: FormFieldDefinition;
    /** The renderer registry. Constructed once at app boot via `createDefaultRegistry` and extended by the consumer. */
    registry: RendererRegistry;
    /**
     * The per-field type-ahead fetcher resolver. Required when
     * any field in the form has a `valueSource.kind ===
     * 'endpoint'`. Passed through to `TypeAheadField`.
     */
    fetchTypeAheadFor?: FetchTypeAheadFor;
    /**
     * Override the read-only / disabled flag. Defaults to
     * `false` (editable). Read-only `id` and `version` fields
     * should pass `true`; the BFF round-trips these without
     * user edits.
     */
    disabled?: boolean;
}

export function FormField(props: FormFieldProps): JSX.Element {
    const { name, definition, registry, fetchTypeAheadFor, disabled } = props;
    const { label, required, placeholder } = definition;
    const rhf = useFormContext();
    const Renderer: FieldRenderer | undefined = getRenderer(registry, definition);

    if (!Renderer) {
        // Surface the unmapped-tuple error in the UI so the
        // developer can see which field is the offender. The
        // key is computed but only used for the message.
        const key = rendererKeyFor(definition);
        return (
            <div
                role="alert"
                style={{ color: 'red', padding: '8px', border: '1px solid red' }}
            >
                <strong>No renderer registered for {name}</strong>
                <div>
                    Tuple: <code>{JSON.stringify(key)}</code>
                </div>
            </div>
        );
    }

    return (
        <Controller
            name={name}
            control={rhf.control}
            render={({ field, fieldState }) => {
                const rendererProps: FieldRendererProps & {
                    fetchTypeAheadFor?: FetchTypeAheadFor;
                } = {
                    value: field.value,
                    onChange: field.onChange,
                    definition,
                    name,
                    disabled: disabled ?? false,
                    error: fieldState.error?.message,
                };
                if (fetchTypeAheadFor) {
                    rendererProps.fetchTypeAheadFor = fetchTypeAheadFor;
                }
                return <Renderer {...rendererProps} />;
            }}
        />
    );
}
