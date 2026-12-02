// src/HomePage.test.tsx — Vitest suite for `HomePage`.
// The five `useAuth`, `isStandalone`, panel + SignInShell
// collaborators are mocked so the assertions stay on
// the route-hash + auth-state branching (the panel
// bodies have their own dependencies — HelloPanel
// imports the SDK + TanStack Query; PaginationPanel
// imports MUI DataGrid; SignInShell imports the auth
// libs — none of which are relevant to verify here).

const { useAuthMock, isStandaloneMock } = vi.hoisted(() => ({
    useAuthMock: vi.fn(),
    isStandaloneMock: vi.fn(() => true),
}));
vi.mock('archipelago-architecture-core-react-authentication', () => ({
    useAuth: useAuthMock,
}));
vi.mock('./auth/useStandaloneDetector', () => ({
    isStandalone: isStandaloneMock,
}));
vi.mock('./auth/SignInShell', () => ({
    SignInShell: () => <section data-testid="signin-shell-stub" />,
}));
vi.mock('./HelloPanel', () => ({
    HelloPanel: () => (
        <section data-testid="hello-panel-stub">Hello panel</section>
    ),
}));
vi.mock('./PaginationPanel', () => ({
    PaginationPanel: () => (
        <section data-testid="pagination-panel-stub">
            Pagination panel
        </section>
    ),
}));

import { describe, expect, test, beforeEach, vi } from 'vitest';
import * as React from 'react';
import { render, screen } from '@testing-library/react';
import { HomePage } from './HomePage';

describe('HomePage', () => {
    beforeEach(() => {
        window.location.hash = '';
        useAuthMock.mockReset();
        isStandaloneMock.mockReset();
        isStandaloneMock.mockReturnValue(true);
        useAuthMock.mockReturnValue({
            user: null,
            signIn: vi.fn(),
            signOut: vi.fn(),
            getBearer: vi.fn(),
        });
    });

    test("hash '' + signed in + standalone → Landing (no SignInShell)", () => {
        useAuthMock.mockReturnValue({
            user: { id: 'sub', provider: 'google' },
            signIn: vi.fn(),
            signOut: vi.fn(),
            getBearer: vi.fn(),
        });
        render(<HomePage />);
        expect(
            screen.getByText(/archipelago — pagination example/i),
        ).toBeInTheDocument();
        expect(screen.queryByTestId('signin-shell-stub')).not.toBeInTheDocument();
    });

    test("hash '' + signed out + standalone → SignInShell", () => {
        isStandaloneMock.mockReturnValue(true);
        useAuthMock.mockReturnValue({
            user: null,
            signIn: vi.fn(),
            signOut: vi.fn(),
            getBearer: vi.fn(),
        });
        render(<HomePage />);
        expect(screen.getByTestId('signin-shell-stub')).toBeInTheDocument();
    });

    test("hash '' + signed out + iframe-mounted → Landing (waiting for atoll's Bearer)", () => {
        isStandaloneMock.mockReturnValue(false);
        useAuthMock.mockReturnValue({
            user: null,
            signIn: vi.fn(),
            signOut: vi.fn(),
            getBearer: vi.fn(),
        });
        render(<HomePage />);
        expect(screen.queryByTestId('signin-shell-stub')).not.toBeInTheDocument();
        expect(
            screen.getByText(/archipelago — pagination example/i),
        ).toBeInTheDocument();
    });

    test("hash 'hello' + signed in + standalone → HelloPanel", () => {
        useAuthMock.mockReturnValue({
            user: { id: 'sub', provider: 'google' },
            signIn: vi.fn(),
            signOut: vi.fn(),
            getBearer: vi.fn(),
        });
        window.location.hash = '#/hello';
        render(<HomePage />);
        expect(screen.getByTestId('hello-panel-stub')).toBeInTheDocument();
        expect(screen.queryByTestId('signin-shell-stub')).not.toBeInTheDocument();
    });

    test("hash 'pagination' + signed in + standalone → PaginationPanel", () => {
        useAuthMock.mockReturnValue({
            user: { id: 'sub', provider: 'google' },
            signIn: vi.fn(),
            signOut: vi.fn(),
            getBearer: vi.fn(),
        });
        window.location.hash = '#/pagination';
        render(<HomePage />);
        expect(screen.getByTestId('pagination-panel-stub')).toBeInTheDocument();
        expect(screen.queryByTestId('signin-shell-stub')).not.toBeInTheDocument();
    });

    test("hash 'something-never-seen' + signed in + standalone → Landing (default fallback)", () => {
        useAuthMock.mockReturnValue({
            user: { id: 'sub', provider: 'google' },
            signIn: vi.fn(),
            signOut: vi.fn(),
            getBearer: vi.fn(),
        });
        window.location.hash = '#/something-never-seen';
        render(<HomePage />);
        expect(
            screen.getByText(/archipelago — pagination example/i),
        ).toBeInTheDocument();
    });

    test("hash 'signin' + signed out + iframe-mounted → SignInShell (manual override)", () => {
        // Explicit 'signin' hash triggers the chrome
        // even in iframe-mount mode (where the typical
        // path is the atoll-forwarded Bearer). The GIS
        // overlay authenticates the iframe and the
        // resulting Bearer populates the auth cache.
        isStandaloneMock.mockReturnValue(false);
        useAuthMock.mockReturnValue({
            user: null,
            signIn: vi.fn(),
            signOut: vi.fn(),
            getBearer: vi.fn(),
        });
        window.location.hash = '#/signin';
        render(<HomePage />);
        expect(screen.getByTestId('signin-shell-stub')).toBeInTheDocument();
    });
});
