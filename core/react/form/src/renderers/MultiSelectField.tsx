// MultiSelectField.tsx — the default renderer for
// `(string, list, multiple)` fields.
//
// Renders an MUI `<TextField select multiple>` with options from
// the field's `ServerValueList`. The on-the-wire shape is a
// JSON array of values; the renderer bridges the
// single-string MUI emits to the array the form DTO carries.
//
// A multi-select chip-group alternative (rendering selected
// values as MUI `<Chip>`s) is the natural follow-up renderer for
// the same tuple under a `control` discriminator — e.g.
// `ui: {"control": "chips"}`. The current single-select
// `<TextField select multiple>` is the framework's default.

import { MenuItem, TextField as MuiTextField } from '@mui/material';
import type { ChangeEvent } from 'react';
import type { FieldRendererProps } from '../rendererRegistry';
import type { NamedValue } from '../types';

function sortByOrder(a: NamedValue, b: NamedValue): number {
    const ao = a.order;
    const bo = b.order;
    if (ao === undefined && bo === undefined) return 0;
    if (ao === undefined) return 1;
    if (bo === undefined) return -1;
    if (ao !== bo) return ao - bo;
    return a.value.localeCompare(b.value);
}

/**
 * MUI's `Select` (rendered through `<TextField select multiple>`)
 * emits an array of strings to `onChange`. The form DTO carries
 * the same array — a JSON array of `value` strings. No
 * transformation needed beyond the cast.
 */
function readMultiSelectValue(e: ChangeEvent<HTMLInputElement | HTMLTextAreaElement>): string[] {
    const v = (e.target as HTMLInputElement).value;
    // The MUI multi-select renders to a hidden input whose
    // value is a comma-joined string of selected values when
    // the underlying <select> is a native <select multiple>.
    // We split on comma defensively; the array the consumer
    // gets back is what the form DTO carries.
    if (Array.isArray(v)) return v as unknown as string[];
    return v.split(',').filter((s) => s.length > 0);
}

export function MultiSelectField(props: FieldRendererProps): JSX.Element {
    const { value, onChange, definition, name, disabled, error } = props;
    const { label, required, valueSource } = definition;

    const values: NamedValue[] =
        valueSource.kind === 'list'
            ? [...valueSource.values].sort(sortByOrder)
            : [];

    // Normalize the incoming value: it may be `null`, `undefined`,
    // an empty array, or a populated array. MUI's
    // `<TextField select multiple>` expects an array (and
    // throws on a non-array). Coerce to a string array.
    const currentValue: string[] = Array.isArray(value)
        ? (value as string[])
        : [];

    return (
        <MuiTextField
            name={name}
            select
            // MUI v6+ replaced `<TextField select multiple>`'s
            // `SelectProps={{ multiple: true }}` with
            // `slotProps={{ select: { multiple: true } }}`.
            // The form lib was on v5 until the Bucket C
            // resolution; lifting to v7 forced this switch.
            slotProps={{ select: { multiple: true } }}
            label={label ?? name}
            value={currentValue}
            required={required}
            disabled={disabled}
            error={Boolean(error)}
            helperText={error}
            fullWidth
            margin="normal"
            onChange={(e) => onChange(readMultiSelectValue(e))}
        >
            {values.map((opt) => (
                <MenuItem key={opt.value} value={opt.value}>
                    {opt.label}
                </MenuItem>
            ))}
        </MuiTextField>
    );
}
