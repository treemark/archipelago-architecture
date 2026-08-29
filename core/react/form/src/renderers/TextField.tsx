// TextField.tsx — the default renderer for
// `(string|number|date, free, single)` fields.
//
// Renders a single-line MUI `<TextField>` with the `type` prop
// driven by the field's `dataType` (`text`, `number`, or `date`).
// Reads `Constraints.maxLength` for the `inputProps.maxLength`
// hint and `Constraints.pattern` for the `inputProps.pattern`
// hint. Server-side validation is the single source of truth
// (per `core/spring/form/README.md` "Validation"); the renderer
// uses the constraints only to render input affordances.
//
// Why a `TextField` and not the multi-line variant: the common
// case for the `(free, single)` tuple is a short input (a name,
// a number, a date). A long-form text input (a description, a
// bio) is a different shape — a different `dataType` would
// model it (a future session) and would register its own
// renderer in the same registry.

import { TextField as MuiTextField } from '@mui/material';
import type { FieldRendererProps } from '../rendererRegistry';

/**
 * Coerce a string from the input element to the right
 * `dataType`:
 *   * `number` → `Number(value)` (or `null` when empty, so
 *     RHF's `register` produces `undefined` for the form
 *     payload, matching the server's `@NotNull` semantics).
 *   * `date` → the raw `string` (the `type="date"` input
 *     emits an ISO-8601 `YYYY-MM-DD` string, which is what
 *     `LocalDate.parse` expects on the server).
 *   * `string` (or unknown) → the raw `string`.
 *
 * The server's Jakarta `@NotBlank` / `@NotNull` runs on the
 * post-parse value; the client never enforces presence.
 */
function parseValue(raw: string, dataType: string): unknown {
    if (raw === '') {
        return dataType === 'number' ? null : '';
    }
    if (dataType === 'number') {
        const n = Number(raw);
        return Number.isNaN(n) ? null : n;
    }
    return raw;
}

export function TextField(props: FieldRendererProps): JSX.Element {
    const { value, onChange, definition, name, disabled, error } = props;
    const { dataType, label, placeholder, required, constraints } = definition;

    // Map the framework dataType to MUI's TextField `type` prop.
    // `date` → type="date" (native date picker; no extra dep).
    // `number` → type="number" (numeric keyboard on mobile).
    // `string` (and unknown) → type="text".
    const inputType = dataType === 'date' || dataType === 'number' ? dataType : 'text';

    // Read the input-affordance hints from Constraints. Null / undefined
    // values are dropped (MUI treats them as "no constraint"). The
    // pattern hint is only meaningful for text inputs.
    const maxLength = constraints?.maxLength;
    const pattern = constraints?.pattern;

    return (
        <MuiTextField
            name={name}
            label={label ?? name}
            value={value == null ? '' : String(value)}
            type={inputType}
            required={required}
            disabled={disabled}
            placeholder={placeholder}
            error={Boolean(error)}
            helperText={error}
            fullWidth
            margin="normal"
            inputProps={{
                ...(maxLength !== undefined ? { maxLength } : {}),
                ...(pattern !== undefined && inputType === 'text' ? { pattern } : {}),
            }}
            onChange={(e) => onChange(parseValue(e.target.value, dataType))}
        />
    );
}
