// src/main.test.tsx — Vitest suite for `main.tsx`'s boot
// sequence. Mocks: the framework auth libs (so we don't
// touch the real network), `useStandaloneDetector` (so we
// control iframe-vs-standalone), and `HomePage` (so we
// keep assertions on the mount shape, not the panel
// bodies).
//
// Each test does
//   `vi.resetModules()` + `await import('./main')`
// so the module's top-level `void getGoogleAuthConfig()
//   .then(...).catch(...)` re-runs with the current
// mock state. The hoisted `vi.fn()` instances persist
// across `resetModules()` calls (the static `vi.mock`
// factory returns references to the same hoisted mocks),
// so per-test `mockResolvedValue`/`mockReturnValue`
// dispatches land on the right callsite.

const {
    getGoogleAuthConfigMock,
    GoogleAuthProviderMock,
    BearerMessageReceiverMock,
    HomePageMock,
    isStandaloneMock,
} = vi.hoisted(() => ({
    getGoogleAuthConfigMock: vi.fn(),
    GoogleAuthProviderMock: vi.fn(
        ({
            children,
        }: {
            clientId?: string;
            children?: React.ReactNode;
        }) => (
            <div data-testid="google-auth-provider-stub">
                {children}
            </div>
        ),
    ),
    BearerMessageReceiverMock: vi.fn(
        (props: { allowedOrigins: ReadonlyArray<string> }) => (
            <div
                data-testid="bearer-message-receiver-stub"
                data-origins={JSON.stringify(props.allowedOrigins)}
            />
        ),
    ),
    HomePageMock: vi.fn(() => (
        <div data-testid="home-page-stub">HomePage-stub</div>
    )),
    isStandaloneMock: vi.fn(() => true),
}));

vi.mock(
    'archipelago-architecture-core-react-authentication-google',
    () => ({
        getGoogleAuthConfig: getGoogleAuthConfigMock,
        GoogleAuthProvider: GoogleAuthProviderMock,
    }),
);

vi.mock(
    'archipelago-architecture-core-react-authentication',
    () => ({
        BearerMessageReceiver: BearerMessageReceiverMock,
    }),
);

vi.mock('./auth/useStandaloneDetector', () => ({
    isStandalone: isStandaloneMock,
}));

vi.mock('./HomePage', () => ({
    HomePage: HomePageMock,
}));

import { describe, expect, test, beforeEach, vi } from 'vitest';
import * as React from 'react';
import { waitFor } from '@testing-library/react';

beforeEach(() => {
    vi.resetModules();
    document.body.innerHTML = '<div id="root"></div>';
    getGoogleAuthConfigMock.mockReset();
    isStandaloneMock.mockReset();
    isStandaloneMock.mockReturnValue(true);
    GoogleAuthProviderMock.mockClear();
    BearerMessageReceiverMock.mockClear();
    HomePageMock.mockClear();
});

describe('main.tsx boot sequence', () => {
    test('resolves with non-null clientId → mounts under GoogleAuthProvider + HomePage with that clientId', async () => {
        getGoogleAuthConfigMock.mockResolvedValue({
            googleClientId: 'abc.apps.googleusercontent.com',
        });
        await import('./main');
        await waitFor(() => {
            expect(GoogleAuthProviderMock).toHaveBeenCalled();
        });
        const callArgs = GoogleAuthProviderMock.mock.calls[0][0] as {
            clientId: string;
        };
        expect(callArgs.clientId).toBe(
            'abc.apps.googleusercontent.com',
        );
        expect(HomePageMock).toHaveBeenCalled();
    });

    test('resolves with null clientId → mounts under GoogleAuthProvider with empty-string clientId', async () => {
        getGoogleAuthConfigMock.mockResolvedValue({
            googleClientId: null,
        });
        await import('./main');
        await waitFor(() => {
            expect(GoogleAuthProviderMock).toHaveBeenCalled();
        });
        const callArgs = GoogleAuthProviderMock.mock.calls[0][0] as {
            clientId: string;
        };
        expect(callArgs.clientId).toBe('');
    });

    test('standalone mode → BearerMessageReceiver mounts with empty allow-list (safe no-op)', async () => {
        isStandaloneMock.mockReturnValue(true);
        getGoogleAuthConfigMock.mockResolvedValue({
            googleClientId: 'x',
        });
        await import('./main');
        await waitFor(() => {
            expect(BearerMessageReceiverMock).toHaveBeenCalled();
        });
        const callArgs = BearerMessageReceiverMock.mock.calls[0][0] as {
            allowedOrigins: ReadonlyArray<string>;
        };
        expect(callArgs.allowedOrigins).toEqual([]);
    });

    test('iframe-mounted mode → BearerMessageReceiver mounts with apex allow-list', async () => {
        isStandaloneMock.mockReturnValue(false);
        getGoogleAuthConfigMock.mockResolvedValue({
            googleClientId: 'x',
        });
        await import('./main');
        await waitFor(() => {
            expect(BearerMessageReceiverMock).toHaveBeenCalled();
        });
        const callArgs = BearerMessageReceiverMock.mock.calls[0][0] as {
            allowedOrigins: ReadonlyArray<string>;
        };
        expect(callArgs.allowedOrigins).toEqual([
            'https://dev.archipelago-architecture.com:8443',
        ]);
    });

    test('rejects → #root receives the static error-pre; no provider mount', async () => {
        getGoogleAuthConfigMock.mockRejectedValue(
            new Error('ECONNREFUSED'),
        );
        await import('./main');
        await waitFor(() => {
            const root = document.getElementById('root');
            expect(root?.innerHTML).toContain('seashell-boot-error');
            expect(root?.innerHTML).toContain('ECONNREFUSED');
        });
        expect(GoogleAuthProviderMock).not.toHaveBeenCalled();
        expect(BearerMessageReceiverMock).not.toHaveBeenCalled();
        expect(HomePageMock).not.toHaveBeenCalled();
    });
});
