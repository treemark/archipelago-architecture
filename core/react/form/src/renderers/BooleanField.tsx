// BooleanField.tsx — the default renderer for
// `(boolean, free, single)` fields.
//
// Renders an MUI `<FormControlLabel>` with a `<Switch>` inside,
// wrapped in a `<FormControl>` so the per-field server error
// can render in the framework's error colour under the switch
// via `<FormHelperText>` — the MUI v5 idiom for
// `<Switch>` + inline error. `<FormHelperText>` inside an
// `<FormControl error={true}>` automatically picks up the
// theme's `palette.error.main` colour, matching the
// `helperText` rendering of `<TextField>`, `<SelectField>`,
// `<MultiSelectField>`, and `<TypeAheadField>`. Server-side
// validation is the single source of truth (per
// `core/spring/form/README.md` "Validation"); the renderer
// receives the error string from the `<FormField>`
// dispatcher's `formState.errors[name]?.message` read.
//
// The MUI Switch is the framework's default for boolean
// inputs; a future session that wants a checkbox / radio
// pair would register a `control`-discriminated variant in
// the same registry (e.g. `ui: { "control": "checkbox" }`).

import {
    FormControl,
    FormControlLabel,
    FormHelperText,
    Switch,
} from '@mui/material';
import type { FieldRendererProps } from '../rendererRegistry';

export function BooleanField(props: FieldRendererProps): JSX.Element {
    const { value, onChange, definition, name, disabled, error } = props;
    const { label, required } = definition;

    // Coerce to a boolean. RHF may hand us a string "true"/"false"
    // from a previous register() call; normalize.
    const checked = Boolean(value);
    const hasError = Boolean(error);

    return (
        <FormControl error={hasError} disabled={disabled}>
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
                                {' '}&lowast;
                            </span>
                        )}
                    </span>
                }
            />
            {hasError && (
                <FormHelperText role="alert">{error}</FormHelperText>
            )}
        </FormControl>
    );
}
