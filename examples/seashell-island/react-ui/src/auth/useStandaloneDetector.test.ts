// src/auth/useStandaloneDetector.test.ts — Vitest suite
// for the standalone-mode detector. The helper is pure
// (no React, no fetch) — jsdom's default `window.parent
// === window` is enough for the positive case; we
// override `window.parent` to a fake frame for the
// negative case and restore it after each.

import { describe, expect, test, afterEach } from 'vitest';
import { isStandalone } from './useStandaloneDetector';

describe('isStandalone', () => {
    afterEach(() => {
        // Restore the jsdom default so subsequent tests
        // in this suite (and other suites in the same
        // vitest worker) are unaffected by the override.
        Object.defineProperty(window, 'parent', {
            configurable: true,
            value: window,
            writable: true,
        });
    });

    test('returns true when window.parent === window.self (jsdom default)', () => {
        expect(isStandalone()).toBe(true);
    });

    test('returns false when window.parent !== window.self (iframe-mounted)', () => {
        const fakeParent = {} as Window;
        Object.defineProperty(window, 'parent', {
            configurable: true,
            value: fakeParent,
            writable: true,
        });
        expect(isStandalone()).toBe(false);
    });
});
