// BooleanField.tsx — the default renderer for
// `(boolean, free, single)` fields.
//
// Renders an MUI `<FormControlLabel>` with a `<Switch>` inside.
// The MUI Switch is the framework's default for boolean inputs;
// a future session that wants a checkbox / radio pair would
// register a `control`-discriminated variant in the same
// registry (e.g. `ui: {"control": "checkbox"}`).

import { FormControlLabel, Switch } from '@mui/material';
import type { FieldRendererProps } from '../rendererRegistry';

export function BooleanField(props: FieldRendererProps): JSX.Element {
    const { value, onChange, definition, name, disabled, error } = props;
    const { label, required } = definition;

    // Coerce to a boolean. RHF may hand us a string "true"/"false"
    // from a previous register() call; normalize.
    const checked = Boolean(value);

    return (
        <FormControlLabel
            control={
                <Switch
                    name={name}
                    checked={checked}
                    disabled={disabled}
                    required={required}
                    onChange={(e) => onChange(e.target.checked)}
                />
            }
            label={
                <span>
                    {label ?? name}
                    {required && (
                        <span aria-hidden="true" style={{ color: 'error.main' }}>
                            {' '}*
                        </span>
                    )}
                </span>
            }
        />
    );
}
