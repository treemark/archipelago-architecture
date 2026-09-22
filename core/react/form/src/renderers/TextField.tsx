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
 *   * `integer` → `Number.parseInt(value, 10)` (or `null`
 *     when empty or unparseable). Whole-number coercion; the
 *     UI's `step={1}` constraint prevents fractional input
 *     but a defensive parse covers pasted values.
 *   * `date` → the raw `string` (the `type="date"` input
 *     emits an ISO-8601 `YYYY-MM-DD` string, which is what
 *     `LocalDate.parse` expects on the server).
 *   * `time` → the raw `string` (the `type="time"` input
 *     emits `HH:MM` or `HH:MM:SS`). No timezone; see
 *     `DataTypes` Javadoc.
 *   * `datetime` → the raw `string` (the
 *     `type="datetime-local"` input emits
 *     `YYYY-MM-DDTHH:MM[:SS]`). No timezone; see `DataTypes`
 *     Javadoc.
 *   * `string` (or unknown) → the raw `string`.
 *
 * The server's Jakarta `@NotBlank` / `@NotNull` runs on the
 * post-parse value; the client never enforces presence.
 */
function parseValue(raw: string, dataType: string): unknown {
    if (raw === '') {
        return dataType === 'number' || dataType === 'integer' ? null : '';
    }
    if (dataType === 'number') {
        const n = Number(raw);
        return Number.isNaN(n) ? null : n;
    }
    if (dataType === 'integer') {
        const n = Number.parseInt(raw, 10);
        return Number.isNaN(n) ? null : n;
    }
    return raw;
}

export function TextField(props: FieldRendererProps): JSX.Element {
    const { value, onChange, definition, name, disabled, error } = props;
    const { dataType, label, placeholder, required, constraints } = definition;

    // Map the framework dataType to MUI's TextField `type` prop.
    // `date` → type="date" (native date picker).
    // `time` → type="time" (native time-of-day picker; no date,
    //   no timezone).
    // `datetime` → type="datetime-local" (native date + time
    //   picker; no timezone).
    // `number` → type="number" (numeric keyboard on mobile).
    // `integer` → type="number" with step={1} (whole-number step
    //   to guide the UI's increment controls; the parse path
    //   still defensively truncates fractional input).
    // `string` (and unknown) → type="text".
    const inputType =
        dataType === 'date' ? 'date' :
        dataType === 'time' ? 'time' :
        dataType === 'datetime' ? 'datetime-local' :
        dataType === 'number' || dataType === 'integer' ? 'number' :
        'text';
    const integerStep = dataType === 'integer' ? { step: 1 } : {};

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
                ...integerStep,
            }}
            onChange={(e) => onChange(parseValue(e.target.value, dataType))}
        />
    );
}
