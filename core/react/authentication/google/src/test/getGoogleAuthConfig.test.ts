// src/test/getGoogleAuthConfig.test.ts — Vitest suite for
// the typed wrapper at `core/react/authentication/google/
// src/auth/getGoogleAuthConfig.ts`. The wrapper is a pure
// function (no React render), so jsdom is unnecessary; the
// lib's `vitest.config.ts` already runs under jsdom for
// `<Slot>` / `<GoogleAuthProvider>` tests, and the suite
// just rides on it.
//
// Cross-reference: companion tests at the JVM tier live at
// `core/spring/authentication/google/src/test/.../
// GoogleAuthenticationConfigurationControllerTest.java`
// (5 cases covering the same empty→null record-level
// invariant). The TS suite covers the wire-format
// equivalents (200 + non-string-id, etc).

import {
    describe,
    expect,
    test,
} from 'vitest';
import { getGoogleAuthConfig } from '../auth/getGoogleAuthConfig';

describe('getGoogleAuthConfig', () => {
    const PATH = '/api/auth/google/config';

    function makeFetch(
        body: unknown,
        init: { ok?: boolean; status?: number; statusText?: string } = {},
    ): typeof fetch {
        return (async () => {
            return new Response(
                JSON.stringify(body),
                {
                    status: init.status ?? 200,
                    statusText: init.statusText ?? 'OK',
                    headers: { 'Content-Type': 'application/json' },
                },
            );
        }) as typeof fetch;
    }

    test('returns literal string when googleClientId is a non-empty string', async () => {
        const fetchFn = makeFetch({ googleClientId: 'abc.apps.googleusercontent.com' });
        const config = await getGoogleAuthConfig(PATH, fetchFn);
        expect(fetchFn).toHaveBeenCalledWith(PATH);
        expect(config.googleClientId).toBe('abc.apps.googleusercontent.com');
    });

    test('returns null when googleClientId is null on the wire', async () => {
        const fetchFn = makeFetch({ googleClientId: null });
        const config = await getGoogleAuthConfig(PATH, fetchFn);
        expect(config.googleClientId).toBeNull();
    });

    test('returns null when googleClientId field is missing', async () => {
        const fetchFn = makeFetch({});
        const config = await getGoogleAuthConfig(PATH, fetchFn);
        expect(config.googleClientId).toBeNull();
    });

    test('normalises non-string googleClientId to null (number)', async () => {
        const fetchFn = makeFetch({ googleClientId: 42 });
        const config = await getGoogleAuthConfig(PATH, fetchFn);
        expect(config.googleClientId).toBeNull();
    });

    test('normalises empty string googleClientId to null', async () => {
        const fetchFn = makeFetch({ googleClientId: '' });
        const config = await getGoogleAuthConfig(PATH, fetchFn);
        expect(config.googleClientId).toBeNull();
    });

    test('throws when the response is non-2xx (status + statusText in the message)', async () => {
        const fetchFn = makeFetch(
            { error: 'server error' },
            { status: 500, statusText: 'Internal Server Error' },
        );
        await expect(getGoogleAuthConfig(PATH, fetchFn)).rejects.toThrow(
            /returned 500 Internal Server Error/,
        );
    });

    test('throws when the network fails (cause message preserved)', async () => {
        const fetchFn: typeof fetch = (async () => {
            throw new Error('ECONNREFUSED');
        }) as typeof fetch;
        await expect(getGoogleAuthConfig(PATH, fetchFn)).rejects.toThrow(
            /network failure fetching .*ECONNREFUSED/,
        );
    });

    test('uses /api/auth/google/config as the default path', async () => {
        let observed = '';
        const fetchFn: typeof fetch = (async (input) => {
            observed = String(input);
            return new Response(JSON.stringify({ googleClientId: 'x' }), {
                status: 200,
                statusText: 'OK',
                headers: { 'Content-Type': 'application/json' },
            });
        }) as typeof fetch;
        await getGoogleAuthConfig(undefined, fetchFn);
        expect(observed).toBe('/api/auth/google/config');
    });
});