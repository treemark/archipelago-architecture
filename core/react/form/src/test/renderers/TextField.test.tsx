// TextField.test.tsx — RTL + jsdom tests for the
// `<TextField>` renderer. Asserts that the field's label,
// required-asterisk, placeholder, error, helperText, and
// `Constraints.maxLength` are correctly rendered.
//
// The renderer is driven by RHF's `Controller` in production
// (via `<FormField>`); the tests wrap the renderer in a
// minimal `FormProvider` to mirror the real use site.

import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { FormProvider, useForm } from 'react-hook-form';
import { TextField } from '../../renderers/TextField';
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
 * direct `<TextField>` call) has a `useFormContext` to read
 * from. The `defaultValues` trick is the standard RHF
 * pattern for testing a single field in isolation.
 */
function Harness(props: HarnessProps): JSX.Element {
    const methods = useForm<{ species?: string }>({
        defaultValues: { species: props.defaultValue as string | undefined },
    });
    return (
        <FormProvider {...methods}>
            <TextField
                value={props.defaultValue ?? ''}
                onChange={(v) => {
                    props.onChange?.(v);
                    methods.setValue('species', v as string);
                }}
                definition={props.definition}
                name="species"
                disabled={false}
                error={props.error}
            />
        </FormProvider>
    );
}

describe('<TextField>', () => {
    it('renders the label and the field', () => {
        const definition: FormFieldDefinition = {
            dataType: 'string',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Species',
        };
        render(<Harness definition={definition} />);
        expect(screen.getByLabelText('Species')).toBeInTheDocument();
    });

    it('renders the required-asterisk when required: true', () => {
        const definition: FormFieldDefinition = {
            dataType: 'string',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: true,
            label: 'Species',
        };
        render(<Harness definition={definition} />);
        const input = screen.getByLabelText(/Species/);
        expect(input).toBeRequired();
    });

    it('does NOT render the required-asterisk when required: false', () => {
        const definition: FormFieldDefinition = {
            dataType: 'string',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Species',
        };
        render(<Harness definition={definition} />);
        const input = screen.getByLabelText('Species');
        expect(input).not.toBeRequired();
    });

    it('renders the placeholder', () => {
        const definition: FormFieldDefinition = {
            dataType: 'string',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Species',
            placeholder: 'e.g. Conus magus',
        };
        render(<Harness definition={definition} />);
        const input = screen.getByPlaceholderText('e.g. Conus magus');
        expect(input).toBeInTheDocument();
    });

    it('forwards maxLength from Constraints to the input', () => {
        const definition: FormFieldDefinition = {
            dataType: 'string',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: true,
            label: 'Species',
            constraints: { maxLength: 80 },
        };
        render(<Harness definition={definition} />);
        // MUI's `required: true` adds an asterisk to the label
        // text ("Species *"), so the label-text query needs a
        // regex match.
        const input = screen.getByLabelText(/Species/) as HTMLInputElement;
        expect(input.maxLength).toBe(80);
    });


    it('renders the error and helperText when an error is passed', () => {
        const definition: FormFieldDefinition = {
            dataType: 'string',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: true,
            label: 'Species',
        };
        render(
            <Harness definition={definition} error="Species is required" />
        );
        const input = screen.getByLabelText(/Species/);
        expect(input).toBeInvalid();
        expect(screen.getByText('Species is required')).toBeInTheDocument();
    });

    it('emits a parsed number on change for dataType: "number"', () => {
        const onChange = vi.fn();
        const definition: FormFieldDefinition = {
            dataType: 'number',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Count',
        };
        render(
            <Harness
                definition={definition}
                onChange={onChange}
            />
        );
        const input = screen.getByLabelText('Count') as HTMLInputElement;
        fireEvent.change(input, { target: { value: '42' } });
        expect(onChange).toHaveBeenCalledWith(42);
    });

    it('emits null on empty input for dataType: "number" (not NaN)', () => {
        const onChange = vi.fn();
        const definition: FormFieldDefinition = {
            dataType: 'number',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Count',
        };
        // Start with a non-empty value so the change to ""
        // actually fires a change event (jsdom, like browsers,
        // does not fire `change` when the new value equals
        // the current value).
        render(
            <Harness
                definition={definition}
                defaultValue={5}
                onChange={onChange}
            />
        );
        const input = screen.getByLabelText('Count') as HTMLInputElement;
        expect(input.value).toBe('5');
        fireEvent.change(input, { target: { value: '' } });
        expect(onChange).toHaveBeenCalledWith(null);
    });

    it('uses type="date" for dataType: "date"', () => {
        const definition: FormFieldDefinition = {
            dataType: 'date',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Discovered on',
        };
        render(<Harness definition={definition} />);
        const input = screen.getByLabelText('Discovered on') as HTMLInputElement;
        expect(input.type).toBe('date');
    });

    it('uses type="time" for dataType: "time"', () => {
        const definition: FormFieldDefinition = {
            dataType: 'time',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Closes at',
        };
        render(<Harness definition={definition} />);
        const input = screen.getByLabelText('Closes at') as HTMLInputElement;
        expect(input.type).toBe('time');
    });

    it('uses type="datetime-local" for dataType: "datetime"', () => {
        const definition: FormFieldDefinition = {
            dataType: 'datetime',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Starts at',
        };
        render(<Harness definition={definition} />);
        const input = screen.getByLabelText('Starts at') as HTMLInputElement;
        expect(input.type).toBe('datetime-local');
    });

    it('uses type="number" with step=1 for dataType: "integer"', () => {
        const definition: FormFieldDefinition = {
            dataType: 'integer',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Quantity',
        };
        render(<Harness definition={definition} />);
        const input = screen.getByLabelText('Quantity') as HTMLInputElement;
        expect(input.type).toBe('number');
        expect(input.step).toBe('1');
    });

    it('emits a parsed integer on change for dataType: "integer"', () => {
        const onChange = vi.fn();
        const definition: FormFieldDefinition = {
            dataType: 'integer',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Quantity',
        };
        render(
            <Harness
                definition={definition}
                onChange={onChange}
            />
        );
        const input = screen.getByLabelText('Quantity') as HTMLInputElement;
        fireEvent.change(input, { target: { value: '42' } });
        expect(onChange).toHaveBeenCalledWith(42);
    });

    it('emits null on empty input for dataType: "integer" (not NaN)', () => {
        const onChange = vi.fn();
        const definition: FormFieldDefinition = {
            dataType: 'integer',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            required: false,
            label: 'Quantity',
        };
        // Start with a non-empty value so the change to ""
        // actually fires a change event (jsdom, like browsers,
        // does not fire `change` when the new value equals
        // the current value).
        render(
            <Harness
                definition={definition}
                defaultValue={5}
                onChange={onChange}
            />
        );
        const input = screen.getByLabelText('Quantity') as HTMLInputElement;
        expect(input.value).toBe('5');
        fireEvent.change(input, { target: { value: '' } });
        expect(onChange).toHaveBeenCalledWith(null);
    });
});

