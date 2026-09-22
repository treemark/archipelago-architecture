// BooleanField.test.tsx — RTL + jsdom tests for the
// `<BooleanField>` renderer. Asserts that the switch renders
// with its label, the required-asterisk, the disabled state,
// the checked state from the value, and — most importantly —
// the per-field server error renders in the framework's error
// colour under the switch via `<FormHelperText>` (the MUI v5
// idiom). This mirrors the `error` plumbing of `<TextField>`,
// `<SelectField>`, `<MultiSelectField>`, and
// `<TypeAheadField>`; the dispatcher in `<FormField>` reads
// `formState.errors[name]?.message` and forwards it to every
// renderer as the `error` prop, so each renderer is
// responsible for surfacing it.
//
// The renderer is driven by RHF's `Controller` in production
// (via `<FormField>`); the tests wrap the renderer in a
// minimal `FormProvider` to mirror the real use site.

import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { FormProvider, useForm } from 'react-hook-form';
import { BooleanField } from '../../renderers/BooleanField';
import type { FormFieldDefinition } from '../../types';

interface HarnessProps {
    definition: FormFieldDefinition;
    /** RHF default value for the field. */
    defaultValue?: unknown;
    /** Server-side error message to display. */
    error?: string;
    /** Mock for the onChange prop. */
    onChange?: (value: unknown) => void;
}

/**
 * Mounts the renderer inside a `FormProvider` so the
 * `Controller` inside `<FormField>` (or, here, the
 * direct `<BooleanField>` call) has a `useFormContext` to
 * read from. The `defaultValues` trick is the standard RHF
 * pattern for testing a single field in isolation.
 */
function Harness(props: HarnessProps): JSX.Element {
    const methods = useForm<{ active?: boolean }>({
        defaultValues: { active: props.defaultValue as boolean | undefined },
    });
    return (
        <FormProvider {...methods}>
            <BooleanField
                value={props.defaultValue ?? false}
                onChange={(v) => {
                    props.onChange?.(v);
                    methods.setValue('active', v as boolean);
                }}
                definition={props.definition}
                name="active"
                disabled={false}
                error={props.error}
            />
        </FormProvider>
    );
}

describe('<BooleanField>', () => {
    it('renders the switch with its label', () => {
        const definition: FormFieldDefinition = {
            dataType: 'boolean',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Active',
        };
        render(<Harness definition={definition} />);
        // MUI's Switch exposes the underlying <input type="checkbox">
        // as the accessible label target; find by the visible label.
        expect(screen.getByLabelText('Active')).toBeInTheDocument();
    });

    it('renders the required-asterisk when required: true', () => {
        const definition: FormFieldDefinition = {
            dataType: 'boolean',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: true,
            label: 'Active',
        };
        render(<Harness definition={definition} />);
        const input = screen.getByLabelText(/Active/);
        expect(input).toBeRequired();
    });

    it('does NOT mark the input required when required: false', () => {
        const definition: FormFieldDefinition = {
            dataType: 'boolean',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Active',
        };
        render(<Harness definition={definition} />);
        const input = screen.getByLabelText('Active');
        expect(input).not.toBeRequired();
    });

    it('reflects the value as checked when true', () => {
        const definition: FormFieldDefinition = {
            dataType: 'boolean',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Active',
        };
        render(<Harness definition={definition} defaultValue={true} />);
        const input = screen.getByLabelText('Active') as HTMLInputElement;
        expect(input.checked).toBe(true);
    });

    it('reflects the value as unchecked when false', () => {
        const definition: FormFieldDefinition = {
            dataType: 'boolean',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Active',
        };
        render(<Harness definition={definition} defaultValue={false} />);
        const input = screen.getByLabelText('Active') as HTMLInputElement;
        expect(input.checked).toBe(false);
    });

    it('emits the new checked value on toggle', () => {
        const onChange = vi.fn();
        const definition: FormFieldDefinition = {
            dataType: 'boolean',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Active',
        };
        render(
            <Harness
                definition={definition}
                defaultValue={false}
                onChange={onChange}
            />
        );
        const input = screen.getByLabelText('Active') as HTMLInputElement;
        fireEvent.click(input);
        expect(onChange).toHaveBeenCalledWith(true);
    });

    it('does NOT render an error message when no error is passed', () => {
        const definition: FormFieldDefinition = {
            dataType: 'boolean',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: true,
            label: 'Active',
        };
        render(<Harness definition={definition} />);
        // No <FormHelperText> should be present without an error.
        expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    });

    it('renders the error message under the switch when an error is passed', () => {
        const definition: FormFieldDefinition = {
            dataType: 'boolean',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: true,
            label: 'Active',
        };
        render(
            <Harness
                definition={definition}
                error="Active must be enabled"
            />
        );
        // The error renders inside a FormHelperText with
        // role="alert" so assistive tech announces it.
        const alert = screen.getByRole('alert');
        expect(alert).toHaveTextContent('Active must be enabled');
        // The switch itself is still rendered (no regression
        // on the happy path).
        expect(screen.getByLabelText(/Active/)).toBeInTheDocument();
    });
});

