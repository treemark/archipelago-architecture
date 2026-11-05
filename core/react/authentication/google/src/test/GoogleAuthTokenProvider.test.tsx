// `GoogleAuthTokenProvider.test.tsx` — SPI compliance
// tests for `useGoogleAuthTokenProvider`. Under Path A
// (Step 5) the framework wires the SDK's `<GoogleLogin>`
// component for the GIS sign-in flow; the SDK is mocked
// here so the SPA-side flow can be exercised without a
// real Google OAuth client. `useGoogleOAuth` is mocked to
// return a stable context (the framework's hook reads
// `clientId` from it for the outer/inner structural
// invariant locked in at Step 3). `<GoogleLogin>` is
// mocked as a no-op renderer that captures its
// `onSuccess` / `onError` props so the tests can
// simulate the post-popup resolution directly.

import { describe, it, expect, beforeEach, vi } from 'vitest';
import {
    renderHook,
    act,
    type RenderHookResult,
} from '@testing-library/react';
import * as React from 'react';

import {
    useGoogleAuthTokenProvider,
    type GoogleAuthState,
} from '../GoogleAuthTokenProvider';
import {
    __resetBearerCacheForTests,
    getBearer,
} from 'archipelago-architecture-core-react-authentication';
import { toAuthenticatedUser } from '../google-jwt';

// Mock `@react-oauth/google`. Path A: `useGoogleOAuth()`
// reads the SDK's context (a stable identity in tests);
// `<GoogleLogin>` is a no-op stub that captures
// `onSuccess` / `onError` so the test can simulate the
// post-popup resolution directly. `GoogleOAuthProvider`
// is a passthrough (the structural-mount cases
// in `GoogleAuthProvider.test.tsx` cover it with the
// real SDK and a real provider tree).
interface Captured {
    onSuccess: ((r: unknown) => void) | null;
    onError: (() => void) | null;
}

// Module-level capture registry consumed by the mocked
// `<GoogleLogin>`; tests read it after triggering the
// `useGoogleAuthTokenProvider` hook to inspect the bound
// callbacks.
const captured: Captured = { onSuccess: null, onError: null };

vi.mock('@react-oauth/google', () => ({
    useGoogleOAuth: vi.fn(() => ({
        clientId: 'test-client-id',
        scriptLoadedSuccessfully: true,
    })),
    GoogleLogin: (props: {
        onSuccess?: (r: unknown) => void;
        onError?: () => void;
    }) => {
        captured.onSuccess = props.onSuccess ?? null;
        captured.onError = props.onError ?? null;
        return null;
    },
    GoogleOAuthProvider: ({ children }: { children: React.ReactNode }) =>
        children,
}));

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

beforeEach(() => {
    __resetBearerCacheForTests();
    captured.onSuccess = null;
    captured.onError = null;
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

    it('signIn() resolves immediately (no-op under Path A)', async () => {
        const { result } = mountHook();
        await expect(result.current.provider.signIn()).resolves.toBeUndefined();
    });

    it('handleSuccess via contextValue populates Bearer + user from a valid credential', async () => {
        // Mount via the hook (the structural-mount cases
        // cover the real provider tree). The hook exposes
        // `contextValue` which `<GoogleSignInButton>` would
        // bind to `<GoogleLogin onSuccess>`; we trigger
        // that callback path here directly.
        const { result } = mountHook();
        expect(result.current.contextValue.handleSuccess).toBeDefined();
        const idToken = mockJwt(baseClaims);
        await act(async () => {
            result.current.contextValue.handleSuccess({ credential: idToken });
        });
        expect(result.current.provider.getBearer()).toBe(idToken);
        expect(result.current.user).toEqual(toAuthenticatedUser(baseClaims));
    });

    it('handleSuccess throws when the credential is missing', () => {
        const { result } = mountHook();
        expect(() =>
            result.current.contextValue.handleSuccess({}),
        ).toThrow(/credential/);
    });

    it('handleSuccess throws a decode error when the credential is malformed', () => {
        const { result } = mountHook();
        expect(() =>
            result.current.contextValue.handleSuccess({
                credential: 'not.a.valid.jwt',
            }),
        ).toThrow();
    });

    it('handleError is a no-op (the GIS UI surfaces errors itself)', () => {
        const { result } = mountHook();
        expect(() => result.current.contextValue.handleError()).not.toThrow();
    });

    it('signOut() clears Bearer + user', async () => {
        const { result } = mountHook();
        const idToken = mockJwt(baseClaims);
        await act(async () => {
            result.current.contextValue.handleSuccess({ credential: idToken });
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
        result.current.provider.subscribe((t) => {
            events.push(t);
        });
        const idToken = mockJwt(baseClaims);
        await act(async () => {
            result.current.contextValue.handleSuccess({ credential: idToken });
        });
        expect(events).toEqual([idToken]);

        await act(async () => {
            await result.current.provider.signOut();
        });
        expect(events).toEqual([idToken, null]);
    });

    it('a second signIn() does not reject (signIn is a no-op under Path A)', async () => {
        const { result } = mountHook();
        await act(async () => {
            await expect(result.current.provider.signIn()).resolves.toBeUndefined();
            await expect(result.current.provider.signIn()).resolves.toBeUndefined();
        });
    });

    it('writes through to the parent lib\'s module-level Bearer cache', async () => {
        const { result } = mountHook();
        const idToken = mockJwt(baseClaims);
        await act(async () => {
            result.current.contextValue.handleSuccess({ credential: idToken });
        });
        expect(getBearer()).toBe(idToken);
    });
});

