import { describe, expect, test, vi } from 'vitest';
import { getAtollConfig } from './getAtollConfig';

/**
 * Vitest suite for `getAtollConfig`. The fetcher is a pure
 * POJO with `fetch` injection; no DOM is required for any of
 * the cases here — `environment: 'jsdom'` is only used by the
 * sibling `usePostMessageSender.test.tsx`.
 *
 * Covers all four normalisation branches in the fetcher:
 *   - literal non-empty string passthrough;
 *   - non-string / missing / empty-string → null;
 *   - non-2xx → throws;
 *   - network failure → throws.
 */
describe('getAtollConfig', () => {
    test('returns literal string when googleClientId is a non-empty string', async () => {
        const fetchFn = vi.fn().mockResolvedValue({
            ok: true,
            json: async () => ({
                googleClientId: 'abc.apps.googleusercontent.com',
            }),
        });

        const config = await getAtollConfig('/api/atoll/config', fetchFn);

        expect(fetchFn).toHaveBeenCalledWith('/api/atoll/config');
        expect(config.googleClientId).toBe('abc.apps.googleusercontent.com');
    });

    test('returns null when googleClientId is null on the wire', async () => {
        const fetchFn = vi.fn().mockResolvedValue({
            ok: true,
            json: async () => ({ googleClientId: null }),
        });

        const config = await getAtollConfig('/api/atoll/config', fetchFn);

        expect(config.googleClientId).toBeNull();
    });

    test('returns null when googleClientId field is missing', async () => {
        const fetchFn = vi.fn().mockResolvedValue({
            ok: true,
            json: async () => ({}),
        });

        const config = await getAtollConfig('/api/atoll/config', fetchFn);

        expect(config.googleClientId).toBeNull();
    });

    test('normalises non-string googleClientId to null (number)', async () => {
        const fetchFn = vi.fn().mockResolvedValue({
            ok: true,
            json: async () => ({ googleClientId: 42 }),
        });

        const config = await getAtollConfig('/api/atoll/config', fetchFn);

        expect(config.googleClientId).toBeNull();
    });

    test('normalises empty string googleClientId to null', async () => {
        // Defensive: the BFF layer normalises empty → null but a
        // non-pacific-atoll BFF could serve a literal empty string.
        const fetchFn = vi.fn().mockResolvedValue({
            ok: true,
            json: async () => ({ googleClientId: '' }),
        });

        const config = await getAtollConfig('/api/atoll/config', fetchFn);

        expect(config.googleClientId).toBeNull();
    });

    test('throws on non-2xx response', async () => {
        const fetchFn = vi.fn().mockResolvedValue({
            ok: false,
            status: 503,
            statusText: 'Service Unavailable',
        });

        await expect(
            getAtollConfig('/api/atoll/config', fetchFn),
        ).rejects.toThrow(/503.*Service Unavailable/);
    });

    test('throws on network failure with cause message', async () => {
        const fetchFn = vi.fn().mockRejectedValue(
            new Error('DNS resolution failed'),
        );

        await expect(
            getAtollConfig('/api/atoll/config', fetchFn),
        ).rejects.toThrow(/DNS resolution failed/);
    });

    test('uses the default /api/atoll/config path on omitted argument', async () => {
        const fetchFn = vi.fn().mockResolvedValue({
            ok: true,
            json: async () => ({ googleClientId: null }),
        });

        await getAtollConfig(undefined, fetchFn);

        expect(fetchFn).toHaveBeenCalledWith('/api/atoll/config');
    });
});
