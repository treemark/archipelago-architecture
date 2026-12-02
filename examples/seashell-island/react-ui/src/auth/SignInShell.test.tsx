// src/auth/SignInShell.test.tsx — Vitest suite for
// `SignInShell`. Both framework deps
// (`archipelago-architecture-core-react-authentication`
// + `…-google`) are mocked: the chrome only
// consumes `useAuth()` from the SPI lib and renders
// `<GoogleSignInButton>` from the provider sibling;
// mocking both keeps the assertions on
// hash-routing + UI surface rather than the GIS
// round-trip.

const { useAuthMock } = vi.hoisted(() => ({
    useAuthMock: vi.fn(),
}));
vi.mock('archipelago-architecture-core-react-authentication', () => ({
    useAuth: useAuthMock,
}));
vi.mock(
    'archipelago-architecture-core-react-authentication-google',
    () => ({
        GoogleSignInButton: () => (
            <button
                type="button"
                className="google-signin-button-stub"
            >
                Sign in with Google
            </button>
        ),
    }),
);

import { describe, expect, test, beforeEach, vi } from 'vitest';
import * as React from 'react';
import { render, screen } from '@testing-library/react';
import { SignInShell } from './SignInShell';

describe('SignInShell', () => {
    beforeEach(() => {
        window.location.hash = '';
        useAuthMock.mockReset();
        useAuthMock.mockReturnValue({
            user: null,
            signIn: vi.fn(),
            signOut: vi.fn(),
            getBearer: vi.fn(),
        });
    });

    test('renders the GIS sign-in button when user is null', () => {
        render(<SignInShell />);
        expect(
            screen.getByRole('button', { name: /sign in with google/i }),
        ).toBeInTheDocument();
        expect(
            screen.getByRole('heading', { name: /sign in required/i }),
        ).toBeInTheDocument();
    });

    test('clears hash from #/signin to "" when user transitions to non-null', () => {
        window.location.hash = '#/signin';
        useAuthMock.mockReturnValue({
            user: {
                id: 'sub',
                provider: 'google',
            },
            signIn: vi.fn(),
            signOut: vi.fn(),
            getBearer: vi.fn(),
        });
        render(<SignInShell />);
        expect(window.location.hash).toBe('');
    });

    test('does not touch hash when already empty + user is non-null', () => {
        window.location.hash = '';
        useAuthMock.mockReturnValue({
            user: { id: 'sub', provider: 'google' },
            signIn: vi.fn(),
            signOut: vi.fn(),
            getBearer: vi.fn(),
        });
        render(<SignInShell />);
        expect(window.location.hash).toBe('');
    });

    test('hash stays on signin when sign-in has not produced a user yet', () => {
        // Stand-in for the master-plan (b2) "failed sign-in
        // stays on 'signin'" clause: the GIS overlay reports
        // the error in its own UI; from this component's
        // vantage point `user` is still `null` and the hash
        // is unchanged.
        window.location.hash = '#/signin';
        render(<SignInShell />);
        expect(window.location.hash).toBe('#/signin');
    });
});
