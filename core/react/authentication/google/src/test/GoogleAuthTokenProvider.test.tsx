// `GoogleAuthTokenProvider.test.tsx` — SPI compliance
// tests for `useGoogleAuthTokenProvider`. The
// `@react-oauth/google` SDK is mocked so the SPA-side flow
// can be exercised without a real Google OAuth client.

import { describe, it, expect, beforeEach, vi } from 'vitest';
import {
    renderHook,
    act,
    type RenderHookResult,
} from '@testing-library/react';
import * as React from 'react';
import {
    useGoogleLogin,
    GoogleOAuthProvider,
} from '@react-oauth/google';

import {
    useGoogleAuthTokenProvider,
    type GoogleAuthState,
} from '../GoogleAuthTokenProvider';
import {
    __resetBearerCacheForTests,
    getBearer,
} from 'archipelago-architecture-core-react-authentication';
import { toAuthenticatedUser } from '../google-jwt';

// Mock `@react-oauth/google`. The GIS context is irrelevant
// to unit tests; `useGoogleLogin`'s `onSuccess`/`onError`
// callbacks are captured so the test can simulate the post-
// popup resolution directly. `GoogleOAuthProvider` is a
// passthrough.
vi.mock('@react-oauth/google', () => ({
    useGoogleLogin: vi.fn(),
    GoogleOAuthProvider: ({ children }: { children: React.ReactNode }) =>
        children,
}));
void GoogleOAuthProvider;

function base64url(input: string): string {
    const b64 = btoa(input);
    return b64.replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function mockJwt(claims: Record<string, unknown>): string {
    const header = base64url(
        JSON.stringify({ alg: 'RS256', typ: 'JWT', kid: 'test' }),
    );
    const payload = base64url(JSON.stringify(claims));
    const signature = base64url('mock-signature');
    return `${header}.${payload}.${signature}`;
}

const baseClaims = {
    sub: 'user-123',
    aud: 'test-client-id',
    iss: 'https://accounts.google.com',
    exp: 9_999_999_999,
    iat: 1,
    email: 'user@example.com',
    email_verified: true,
    name: 'User Name',
    picture: 'https://example.com/pic.png',
    given_name: 'User',
    locale: 'en',
};

interface Captured {
    success: ((r: unknown) => void) | null;
    error: ((r: unknown) => void) | null;
    triggerCalls: number;
}

let captured: Captured = { success: null, error: null, triggerCalls: 0 };

beforeEach(() => {
    __resetBearerCacheForTests();
    captured = { success: null, error: null, triggerCalls: 0 };
    vi.mocked(useGoogleLogin).mockImplementation((opts: unknown) => {
        const o = opts as {
            onSuccess?: (r: unknown) => void;
            onError?: (r: unknown) => void;
        };
        captured.success = o.onSuccess ?? null;
        captured.error = o.onError ?? null;
        const trigger = (): void => {
            captured.triggerCalls += 1;
        };
        return trigger as unknown as () => void;
    });
});

function mountHook(): RenderHookResult<GoogleAuthState, unknown> {
    return renderHook(() =>
        useGoogleAuthTokenProvider({ clientId: 'test-client-id' }),
    );
}

describe('useGoogleAuthTokenProvider (SPI compliance)', () => {
    it('starts with no Bearer and no user', () => {
        const { result } = mountHook();
        expect(result.current.provider.getBearer()).toBeNull();
        expect(result.current.user).toBeNull();
    });

    it('signIn() resolves and populates Bearer + user from a valid JWT', async () => {
        const { result } = mountHook();
        const idToken = mockJwt(baseClaims);
        await act(async () => {
            const promise = result.current.provider.signIn();
            expect(captured.triggerCalls).toBe(1);
            captured.success?.({ credential: idToken });
            await promise;
        });
        expect(result.current.provider.getBearer()).toBe(idToken);
        expect(result.current.user).toEqual(toAuthenticatedUser(baseClaims));
    });

    it('signIn() rejects when the response has no `credential`', async () => {
        const { result } = mountHook();
        await act(async () => {
            const promise = result.current.provider.signIn();
            captured.success?.({ access_token: 'no-jwt' });
            await expect(promise).rejects.toThrow(/credential/);
        });
    });

    it('signIn() rejects with the Google OAuth error', async () => {
        const { result } = mountHook();
        await act(async () => {
            const promise = result.current.provider.signIn();
            captured.error?.({
                error: 'popup_closed_by_user',
                error_description: 'User closed the popup.',
            });
            await expect(promise).rejects.toThrow(/popup_closed_by_user/);
        });
    });

    it('signIn() rejects when the credential is malformed', async () => {
        const { result } = mountHook();
        await act(async () => {
            const promise = result.current.provider.signIn();
            captured.success?.({ credential: 'not.a.valid.jwt' });
            await expect(promise).rejects.toThrow();
        });
    });

    it('signOut() clears Bearer + user', async () => {
        const { result } = mountHook();
        const idToken = mockJwt(baseClaims);
        await act(async () => {
            const p = result.current.provider.signIn();
            captured.success?.({ credential: idToken });
            await p;
        });
        expect(result.current.provider.getBearer()).toBe(idToken);
        await act(async () => {
            await result.current.provider.signOut();
        });
        expect(result.current.provider.getBearer()).toBeNull();
        expect(result.current.user).toBeNull();
    });

    it('subscribe(cb) fires on Bearer change and stops after unsubscribe', async () => {
        const { result } = mountHook();
        const events: Array<string | null> = [];
        // Subscribe is on the current provider instance;
        // the closure captures state via the SDK's
        // subscribersRef — keep the unsubscribe attached
        // to a stable reference.
        result.current.provider.subscribe((t) => {
            events.push(t);
        });
        // Re-read after subscribing in case the React
        // state referenced the same provider (memoized).
        const provider = result.current.provider;
        const idToken = mockJwt(baseClaims);
        await act(async () => {
            const p = provider.signIn();
            captured.success?.({ credential: idToken });
            await p;
        });
        expect(events).toEqual([idToken]);

        await act(async () => {
            await result.current.provider.signOut();
        });
        expect(events).toEqual([idToken, null]);
    });

    it('a second signIn() while the first is pending rejects', async () => {
        const { result } = mountHook();
        await act(async () => {
            const first = result.current.provider.signIn();
            expect(captured.triggerCalls).toBe(1);
            await expect(result.current.provider.signIn()).rejects.toThrow(
                /already in progress/,
            );
            expect(captured.triggerCalls).toBe(1);
            captured.success?.({ credential: mockJwt(baseClaims) });
            await first;
        });
    });

    it('writes through to the parent lib\'s module-level Bearer cache', async () => {
        const { result } = mountHook();
        const idToken = mockJwt(baseClaims);
        await act(async () => {
            const p = result.current.provider.signIn();
            captured.success?.({ credential: idToken });
            await p;
        });
        expect(getBearer()).toBe(idToken);
    });
});

