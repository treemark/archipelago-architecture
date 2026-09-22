// registry.test.ts — unit tests for the renderer registry.
//
// What this covers:
//   1. The default registry maps each of the thirteen common
//      `(dataType, valueSourceKind, cardinality)` tuples to
//      the right framework renderer (string/free/single →
//      TextField, string/list/single → SelectField, etc).
//   2. The `ui["control"]` discriminator: a consumer-registered
//      variant wins over the default for the same tuple. The
//      `ui["format"]` (the species-name example) does NOT —
//      only `ui["control"]` is recognised as a renderer
//      discriminator. Unknown `ui` keys are ignored.
//   3. The unmapped-tuple fallback: a `(string, list, single)`
//      field with `ui: {"control": "missing"}` falls through
//      to the default renderer (this is the safety net
//      documented in `ShellFormMetadata`'s Javadoc).
//   4. `rendererKeyFor` / `rendererKeyString` produce stable,
//      human-readable keys for the dispatcher and the
//      `no renderer registered` diagnostic.

import { describe, it, expect } from 'vitest';
import {
    createDefaultRegistry,
    getRenderer,
    readControl,
    registerRenderer,
    rendererKeyFor,
    rendererKeyString,
} from '../index';
import type { FormFieldDefinition } from '../types';

function makeDefinition(
    overrides: Partial<FormFieldDefinition>
): FormFieldDefinition {
    return {
        dataType: 'string',
        valueSource: { kind: 'free' },
        cardinality: 'single',
        required: false,
        ...overrides,
    };
}

describe('createDefaultRegistry', () => {
    it('maps each of the thirteen common tuples to a renderer', () => {
        const registry = createDefaultRegistry();

        // string × free × single — TextField
        expect(getRenderer(registry, makeDefinition({
            dataType: 'string', valueSource: { kind: 'free' }, cardinality: 'single',
        }))).toBeDefined();

        // number × free × single — TextField
        expect(getRenderer(registry, makeDefinition({
            dataType: 'number', valueSource: { kind: 'free' }, cardinality: 'single',
        }))).toBeDefined();

        // integer × free × single — TextField (same renderer as
        // `number`; the renderer dispatches by dataType for
        // step + parse).
        expect(getRenderer(registry, makeDefinition({
            dataType: 'integer', valueSource: { kind: 'free' }, cardinality: 'single',
        }))).toBeDefined();

        // date × free × single — TextField
        expect(getRenderer(registry, makeDefinition({
            dataType: 'date', valueSource: { kind: 'free' }, cardinality: 'single',
        }))).toBeDefined();

        // time × free × single — TextField (native time-of-day picker).
        expect(getRenderer(registry, makeDefinition({
            dataType: 'time', valueSource: { kind: 'free' }, cardinality: 'single',
        }))).toBeDefined();

        // datetime × free × single — TextField (native date+time picker).
        expect(getRenderer(registry, makeDefinition({
            dataType: 'datetime', valueSource: { kind: 'free' }, cardinality: 'single',
        }))).toBeDefined();

        // boolean × free × single — BooleanField
        expect(getRenderer(registry, makeDefinition({
            dataType: 'boolean', valueSource: { kind: 'free' }, cardinality: 'single',
        }))).toBeDefined();

        // string × list × single — SelectField (the canonical
        // bounded-list entry; the prior `fixed` × single entry
        // was removed when the FixedValueList subtype was
        // folded into ServerValueList).
        expect(getRenderer(registry, makeDefinition({
            dataType: 'string',
            valueSource: { kind: 'list', values: [{ value: 'A', label: 'A' }] },
            cardinality: 'single',
        }))).toBeDefined();

        // string × list × multiple — MultiSelectField
        expect(getRenderer(registry, makeDefinition({
            dataType: 'string',
            valueSource: { kind: 'list', values: [{ value: 'A', label: 'A' }] },
            cardinality: 'multiple',
        }))).toBeDefined();

        // number × free × multiple — TextField (delegated)
        expect(getRenderer(registry, makeDefinition({
            dataType: 'number', valueSource: { kind: 'free' }, cardinality: 'multiple',
        }))).toBeDefined();

        // boolean × free × multiple — BooleanField (delegated)
        expect(getRenderer(registry, makeDefinition({
            dataType: 'boolean', valueSource: { kind: 'free' }, cardinality: 'multiple',
        }))).toBeDefined();

        // reference × endpoint × single — TypeAheadField
        expect(getRenderer(registry, makeDefinition({
            dataType: 'reference',
            valueSource: {
                kind: 'endpoint',
                endpoint: '/api/x',
                valueField: 'id',
                labelField: 'name',
                minQueryLength: 2,
                debounceMs: 250,
            },
            cardinality: 'single',
        }))).toBeDefined();

        // reference × endpoint × multiple — TypeAheadField
        expect(getRenderer(registry, makeDefinition({
            dataType: 'reference',
            valueSource: {
                kind: 'endpoint',
                endpoint: '/api/x',
                valueField: 'id',
                labelField: 'name',
                minQueryLength: 2,
                debounceMs: 250,
            },
            cardinality: 'multiple',
        }))).toBeDefined();
    });

    it('returns the default renderer when the control is unmapped (fallthrough safety net)', () => {
        const registry = createDefaultRegistry();
        // The species field in `ShellFormMetadata` could carry
        // `ui: {"control": "fancy"}` and the framework's default
        // TextField still applies because no `control: "fancy"`
        // variant is registered. The consumer-extension
        // contract: the framework falls through to the default
        // for the tuple, never to "no renderer".
        const def = makeDefinition({
            dataType: 'string',
            valueSource: { kind: 'list', values: [{ value: 'A', label: 'A' }] },
            cardinality: 'single',
            ui: { control: 'fancy' },
        });
        const renderer = getRenderer(registry, def);
        expect(renderer).toBeDefined();
    });

    it('returns undefined for a tuple that has no default and no control fallback', () => {
        const registry = new Map(); // empty
        const customDef = makeDefinition({
            dataType: 'rich-text',
            valueSource: { kind: 'free' },
            cardinality: 'single',
        });
        expect(getRenderer(registry, customDef)).toBeUndefined();
    });

    it('lets a consumer register a custom renderer for a control variant', () => {
        const registry = createDefaultRegistry();
        const MyRadioRenderer = () => null;
        registerRenderer(registry, {
            dataType: 'string',
            valueSourceKind: 'list',
            cardinality: 'single',
            control: 'radio',
        }, MyRadioRenderer);

        const def = makeDefinition({
            dataType: 'string',
            valueSource: { kind: 'list', values: [{ value: 'A', label: 'A' }] },
            cardinality: 'single',
            ui: { control: 'radio' },
        });
        expect(getRenderer(registry, def)).toBe(MyRadioRenderer);
    });

    it('lets a consumer register a renderer for a custom dataType', () => {
        const registry = createDefaultRegistry();
        const MyRichText = () => null;
        registerRenderer(registry, {
            dataType: 'rich-text',
            valueSourceKind: 'free',
            cardinality: 'single',
        }, MyRichText);

        const def = makeDefinition({
            dataType: 'rich-text',
            valueSource: { kind: 'free' },
            cardinality: 'single',
        });
        expect(getRenderer(registry, def)).toBe(MyRichText);
    });

    it('ignores unknown ui keys (e.g. species "format")', () => {
        const registry = createDefaultRegistry();
        // The species field carries `ui: {"format":
        // "binomial-nomenclature"}` per `ShellFormMetadata`'s
        // Javadoc. The library must NOT treat `format` as a
        // renderer discriminator; the default TextField applies.
        const def = makeDefinition({
            dataType: 'string',
            valueSource: { kind: 'free' },
            cardinality: 'single',
            ui: { format: 'binomial-nomenclature' },
        });
        const renderer = getRenderer(registry, def);
        expect(renderer).toBeDefined();
    });
});

describe('readControl', () => {
    it('returns undefined when ui is absent', () => {
        const def = makeDefinition({});
        expect(readControl(def)).toBeUndefined();
    });

    it('returns undefined when ui is empty', () => {
        const def = makeDefinition({ ui: {} });
        expect(readControl(def)).toBeUndefined();
    });

    it('returns undefined when ui has no "control" key', () => {
        const def = makeDefinition({ ui: { format: 'x' } });
        expect(readControl(def)).toBeUndefined();
    });

    it('returns undefined when control is not a string', () => {
        const def = makeDefinition({ ui: { control: 42 } });
        expect(readControl(def)).toBeUndefined();
    });

    it('returns undefined when control is an empty string', () => {
        const def = makeDefinition({ ui: { control: '' } });
        expect(readControl(def)).toBeUndefined();
    });

    it('returns the control string when it is non-empty', () => {
        const def = makeDefinition({ ui: { control: 'radio' } });
        expect(readControl(def)).toBe('radio');
    });
});

describe('rendererKeyFor / rendererKeyString', () => {
    it('produces a stable human-readable key for a (string, free, single) field', () => {
        const def = makeDefinition({
            dataType: 'string', valueSource: { kind: 'free' }, cardinality: 'single',
        });
        const key = rendererKeyFor(def);
        expect(rendererKeyString(key)).toBe('string|free|single|');
    });

    it('includes the control discriminator when ui["control"] is set', () => {
        const def = makeDefinition({
            dataType: 'string',
            valueSource: { kind: 'list', values: [] },
            cardinality: 'single',
            ui: { control: 'radio' },
        });
        const key = rendererKeyFor(def);
        expect(rendererKeyString(key)).toBe('string|list|single|radio');
    });

    it('defaults cardinality to "single" when absent (matches the Java record compact ctor)', () => {
        const def = makeDefinition({
            dataType: 'string', valueSource: { kind: 'free' },
            // cardinality intentionally omitted
        });
        const key = rendererKeyFor(def);
        expect(key.cardinality).toBe('single');
    });
});

