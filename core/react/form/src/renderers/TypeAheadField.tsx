// TypeAheadField.tsx — the default renderer for
// `(reference, endpoint, single)` fields.
//
// Renders an MUI `<Autocomplete>` (freeSolo + single-select)
// that fetches options from the field's `EndpointValue.endpoint`
// as the user types. The debounce and the minimum-query-length
// gate are read from the metadata (`EndpointValue.debounceMs`
// and `EndpointValue.minQueryLength`); the library is
// generator-agnostic, so the actual HTTP call is made by a
// consumer-supplied `fetchTypeAhead` prop (mirroring
// `core/react/pagination`'s `fetchPage` prop contract).
//
// Wire shape: the form DTO carries the value the user picked as
// a `{[valueField]: value, [labelField]: label}` object (e.g.
// `{id: '...', name: 'Shell Beach'}`), and the BFF reads
// `valueField` from that object to persist the reference.
//
// Why a prop and not a hand-rolled fetch: the library must not
// import from a consumer's generated SDK. The `fetchTypeAhead`
// prop is the only surface through which the renderer asks the
// consumer for data.

import {
    Autocomplete,
    CircularProgress,
    TextField as MuiTextField,
} from '@mui/material';
import { useEffect, useRef, useState } from 'react';
import type { FieldRendererProps } from '../rendererRegistry';
import type { EndpointValue } from '../types';

/**
 * The data shape the renderer needs from a type-ahead response
 * item. Matches the `{[valueField], [labelField]}` shape the
 * BFF returns; the consumer is free to send additional
 * properties (the renderer ignores them).
 */
export interface TypeAheadOption {
    [key: string]: unknown;
}

/**
 * The fetch contract. Mirrors `core/react/pagination`'s
 * `FetchPage` prop: the library never imports from a
 * generated SDK; the consumer wires its own data path.
 */
export type FetchTypeAhead = (
    endpoint: string,
    query: string
) => Promise<TypeAheadOption[]>;

/**
 * Per-field `fetchTypeAhead` resolver. The dispatcher passes
 * this to the renderer; the renderer calls
 * `fetchTypeAheadFor(name)(endpoint, query)` to honour a
 * per-field override (some fields may need a different
 * fetcher).
 */
export type FetchTypeAheadFor = (name: string) => FetchTypeAhead;

export function TypeAheadField(
    props: FieldRendererProps & {
        /**
         * The type-ahead fetcher. Required for
         * `EndpointValue` fields. If absent, the renderer
         * falls back to a disabled MUI `<TextField>` (the
         * type-ahead cannot fire without a fetcher; the
         * dispatcher logs a warning via the `role="alert"`
         * `helperText`).
         */
        fetchTypeAheadFor?: FetchTypeAheadFor;
    }
): JSX.Element {
    const {
        value,
        onChange,
        definition,
        name,
        disabled,
        error,
        fetchTypeAheadFor,
    } = props;
    const { label, required, valueSource } = definition;

    // Narrow the valueSource to EndpointValue. The dispatcher
    // only routes here for `valueSource.kind === 'endpoint'`,
    // but the registry is generic over ValueSource. Fall back
    // to a disabled TextField with no options if the kind is
    // wrong (a programming error in the dispatcher).
    if (valueSource.kind !== 'endpoint') {
        return (
            <MuiTextField
                name={name}
                label={label ?? name}
                value=""
                disabled
                fullWidth
                margin="normal"
            />
        );
    }
    // Without a fetcher, the type-ahead cannot fire. Render a
    // disabled TextField with a warning helper text. This
    // matches the dispatcher's "no renderer registered"
    // diagnostic shape: the consumer gets a visible signal
    // that they forgot to wire the fetcher.
    if (!fetchTypeAheadFor) {
        return (
            <MuiTextField
                name={name}
                label={label ?? name}
                value=""
                disabled
                required={required}
                error
                helperText="Type-ahead field is missing its fetchTypeAheadFor prop"
                fullWidth
                margin="normal"
            />
        );
    }
    const endpointValue: EndpointValue = valueSource;
    const {
        endpoint,
        valueField,
        labelField,
        minQueryLength,
        debounceMs,
    } = endpointValue;

    // Local state: the input value (controlled by the
    // Autocomplete), the current options list, the loading
    // flag, and the debounce timer.
    const [inputValue, setInputValue] = useState<string>(() => {
        if (value && typeof value === 'object' && labelField in (value as object)) {
            return String((value as Record<string, unknown>)[labelField] ?? '');
        }
        return '';
    });
    const [options, setOptions] = useState<TypeAheadOption[]>([]);
    const [loading, setLoading] = useState(false);
    const debounceTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
    // Sequence number for the most recent request so a slow
    // earlier request cannot clobber a newer one (mirrors the
    // out-of-order-request handling in
    // `core/react/pagination/src/PaginatedTable.tsx`).
    const requestSeq = useRef(0);


    // The fetch effect. Fires on every input change; debounced
    // by `debounceMs`; gated by `minQueryLength`. Cancels any
    // pending debounce and any in-flight request.
    useEffect(() => {
        if (debounceTimer.current !== null) {
            clearTimeout(debounceTimer.current);
            debounceTimer.current = null;
        }

        // The minQueryLength gate: a query shorter than the
        // configured minimum is a no-op. A value of 0 means
        // "fetch on focus with an empty query" (rarely useful;
        // usually 2 or 3 per the metadata Javadoc).
        if (inputValue.length < minQueryLength) {
            setOptions([]);
            setLoading(false);
            return;
        }

        const mySeq = ++requestSeq.current;
        setLoading(true);
        debounceTimer.current = setTimeout(() => {
            debounceTimer.current = null;
            const fetcher = fetchTypeAheadFor(name);
            fetcher(endpoint, inputValue)
                .then((items) => {
                    if (mySeq !== requestSeq.current) return;
                    // Defensive: the BFF may return items that
                    // don't have the configured valueField /
                    // labelField. Filter them out.
                    const valid = items.filter(
                        (it) =>
                            it != null &&
                            typeof it === 'object' &&
                            valueField in it &&
                            labelField in it
                    );
                    setOptions(valid);
                    setLoading(false);
                })
                .catch(() => {
                    if (mySeq !== requestSeq.current) return;
                    setOptions([]);
                    setLoading(false);
                });
        }, debounceMs);

        return () => {
            if (debounceTimer.current !== null) {
                clearTimeout(debounceTimer.current);
                debounceTimer.current = null;
            }
        };
    }, [inputValue, endpoint, valueField, labelField, minQueryLength, debounceMs, name, fetchTypeAheadFor]);


    return (
        <Autocomplete<TypeAheadOption, false, false, true>
            // The four generic params: <T, Multiple, DisableClearable, FreeSolo>.
            // We want single-select (Multiple=false), clearable
            // (DisableClearable=false), freeSolo=true so the
            // user can type a query without picking first.
            options={options}
            loading={loading}
            disabled={disabled}
            value={(value && typeof value === 'object') ? (value as TypeAheadOption) : null}
            inputValue={inputValue}
            onInputChange={(_e, newValue) => setInputValue(newValue)}
            onChange={(_e, newValue) => onChange(newValue)}
            getOptionLabel={(opt) => String((opt as TypeAheadOption)[labelField] ?? '')}
            isOptionEqualToValue={(opt, val) =>
                String((opt as TypeAheadOption)[valueField]) ===
                String((val as TypeAheadOption)[valueField])
            }
            renderInput={(params) => (
                <MuiTextField
                    {...params}
                    name={name}
                    label={label ?? name}
                    required={required}
                    error={Boolean(error)}
                    helperText={error}
                    fullWidth
                    margin="normal"
                    InputProps={{
                        ...params.InputProps,
                        endAdornment: (
                            <>
                                {loading ? (
                                    <CircularProgress color="inherit" size={20} />
                                ) : null}
                                {params.InputProps.endAdornment}
                            </>
                        ),
                    }}
                />
            )}
        />
    );
}

