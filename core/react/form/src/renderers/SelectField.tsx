// SelectField.tsx — the default renderer for
// `(string, fixed|list, single)` fields.
//
// Renders an MUI `<TextField select>` with options from the
// field's `FixedValueList` or `ServerValueList`. The two
// `valueSource.kind`s are handled identically on the wire (both
// carry a `values: NamedValue[]` array); the discriminator is
// only diagnostic for the BFF.
//
// Order: options are sorted by `order` ascending, with ties
// broken by `value`. Absent `order` values sort last. This is
// the documented wire behaviour: the BFF produces the list, the
// library displays it in the order the BFF chose. The
// library-side sort is a safety net for the rare case where the
// BFF omits `order` for some entries.

import { MenuItem, TextField as MuiTextField } from '@mui/material';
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

export function SelectField(props: FieldRendererProps): JSX.Element {
    const { value, onChange, definition, name, disabled, error } = props;
    const { label, required, valueSource } = definition;

    // Defensive: the dispatcher only routes here for
    // FixedValueList / ServerValueList (both carry `values`),
    // but the type system doesn't carry that narrowing through
    // the registry. Fall back to an empty list to render a
    // graceful empty select.
    const values: NamedValue[] =
        valueSource.kind === 'fixed' || valueSource.kind === 'list'
            ? [...valueSource.values].sort(sortByOrder)
            : [];

    return (
        <MuiTextField
            name={name}
            select
            label={label ?? name}
            value={value == null ? '' : String(value)}
            required={required}
            disabled={disabled}
            error={Boolean(error)}
            helperText={error}
            fullWidth
            margin="normal"
            onChange={(e) => onChange(e.target.value)}
        >
            {values.map((opt) => (
                <MenuItem key={opt.value} value={opt.value}>
                    {opt.label}
                </MenuItem>
            ))}
        </MuiTextField>
    );
}
