// `useIslands` (from `:core:react:atoll`) is hoisted-mocked
// so each test can choose the manifest content. Hoisting
// is required because `vi.mock` factories run before
// imports; declaring `useIslandsMock` via `vi.hoisted`
// gives the factory closure access to it.
const { useIslandsMock } = vi.hoisted(() => ({
    useIslandsMock: vi.fn(),
}));
vi.mock('archipelago-architecture-core-react-atoll', () => ({
    useIslands: useIslandsMock,
}));

import { describe, expect, test, vi, beforeEach, afterEach } from 'vitest';
import * as React from 'react';
import { render, act, waitFor } from '@testing-library/react';
import {
    __resetBearerCacheForTests,
    setBearer as setModuleBearer,
    BEARER_MESSAGE_TYPE,
} from 'archipelago-architecture-core-react-authentication';
import { BearerForwarder } from './usePostMessageSender';

/**
 * Vitest suite for `usePostMessageSender` / `<BearerForwarder>`.
 * `jsdom` provides `document`; we stub `document.querySelectorAll`
 * for iframe enumeration and stub each fabricated iframe's
 * `contentWindow.postMessage` so we can assert on send + origin.
 */
describe('usePostMessageSender', () => {
    let postMessageMock: ReturnType<typeof vi.fn>;
    let querySelectorSpy: ReturnType<typeof vi.spyOn>;

    beforeEach(() => {
        __resetBearerCacheForTests();
        postMessageMock = vi.fn();
        querySelectorSpy = vi.spyOn(document, 'querySelectorAll');
    });

    afterEach(() => {
        querySelectorSpy.mockRestore();
    });

    /**
     * Builds a fake iframe object with a stubbed `contentWindow.postMessage`.
     * Only the fields the hook reads (`src`, `contentWindow`) are set;
     * everything else is `undefined`. Cast to `HTMLIFrameElement` because
     * the hook reads through that type.
     */
    function buildIframe(src: string): HTMLIFrameElement {
        return {
            src,
            contentWindow: {
                postMessage: postMessageMock,
            } as unknown as Window,
        } as unknown as HTMLIFrameElement;
    }

    test('emits Bearer to allowed iframe on mount', async () => {
        querySelectorSpy.mockReturnValue([
            buildIframe('http://localhost:5173/'),
        ] as unknown as NodeListOf<HTMLIFrameElement>);

        act(() => {
            setModuleBearer('test-token');
        });

        render(
            <BearerForwarder
                allowedOrigins={['http://localhost:5173']}
            />,
        );

        await waitFor(() => {
            expect(postMessageMock).toHaveBeenCalledTimes(1);
        });

        const [message, targetOrigin] = postMessageMock.mock.calls[0];
        expect(message).toMatchObject({
            type: BEARER_MESSAGE_TYPE,
            token: 'test-token',
        });
        const messageObj = message as { issuedAt: number };
        expect(typeof messageObj.issuedAt).toBe('number');
        expect(messageObj.issuedAt).toBeGreaterThan(0);
        expect(targetOrigin).toBe('http://localhost:5173');
    });

    test('drops iframe whose origin is NOT allow-listed', async () => {
        querySelectorSpy.mockReturnValue([
            buildIframe('http://other.example.com/'),
        ] as unknown as NodeListOf<HTMLIFrameElement>);

        act(() => {
            setModuleBearer('test-token');
        });

        render(
            <BearerForwarder
                allowedOrigins={['http://localhost:5173']}
            />,
        );

        // Yield one tick so the effect runs even if postMessage isn't called.
        await new Promise((r) => setTimeout(r, 0));

        expect(postMessageMock).not.toHaveBeenCalled();
    });

    test('is a no-op when allowedOrigins is empty', async () => {
        act(() => {
            setModuleBearer('test-token');
        });

        render(<BearerForwarder allowedOrigins={[]} />);

        await new Promise((r) => setTimeout(r, 0));

        // Empty allow-list short-circuits before the DOM scan.
        expect(querySelectorSpy).not.toHaveBeenCalled();
        expect(postMessageMock).not.toHaveBeenCalled();
    });

    test('re-emits null on sign-out (Bearer flip)', async () => {
        querySelectorSpy.mockReturnValue([
            buildIframe('http://localhost:5173/'),
        ] as unknown as NodeListOf<HTMLIFrameElement>);

        act(() => {
            setModuleBearer('test-token');
        });
        render(
            <BearerForwarder
                allowedOrigins={['http://localhost:5173']}
            />,
        );

        await waitFor(() => {
            expect(postMessageMock).toHaveBeenLastCalledWith(
                expect.objectContaining({ token: 'test-token' }),
                'http://localhost:5173',
            );
        });

        // Flip the Bearer to null (sign-out).
        act(() => {
            setModuleBearer(null);
        });

        await waitFor(() => {
            expect(postMessageMock).toHaveBeenLastCalledWith(
                expect.objectContaining({ token: null }),
                'http://localhost:5173',
            );
        });
    });

    test('skips iframe with non-parseable src', async () => {
        const iframe = { src: '', contentWindow: { postMessage: postMessageMock } } as unknown as HTMLIFrameElement;
        querySelectorSpy.mockReturnValue([iframe] as unknown as NodeListOf<HTMLIFrameElement>);

        act(() => {
            setModuleBearer('test-token');
        });

        render(
            <BearerForwarder
                allowedOrigins={['http://localhost:5173']}
            />,
        );

        await new Promise((r) => setTimeout(r, 0));

        // The hook returns early because the empty src fails
        // `if (!rawSrc) return`. The allow-list isn't reached.
        expect(postMessageMock).not.toHaveBeenCalled();
    });

    /**
     * Builds a fake `IslandDescriptor` row. The hook only
     * reads `baseUrl`, so the other fields are stubs.
     */
    function buildIsland(baseUrl: string) {
        return {
            id: 'fake',
            baseUrl,
            label: 'fake',
            pathPrefix: '/fake',
        };
    }

    test('emits Bearer to iframe whose origin matches useIslands() manifest', async () => {
        useIslandsMock.mockReturnValue([
            buildIsland('http://localhost:5173/'),
        ]);
        querySelectorSpy.mockReturnValue([
            buildIframe('http://localhost:5173/'),
        ] as unknown as NodeListOf<HTMLIFrameElement>);

        act(() => {
            setModuleBearer('test-token');
        });

        // No explicit `allowedOrigins` — the hook must
        // derive from the manifest.
        render(<BearerForwarder />);

        await waitFor(() => {
            expect(postMessageMock).toHaveBeenCalledTimes(1);
        });
        const [message, targetOrigin] = postMessageMock.mock.calls[0];
        expect(message).toMatchObject({
            type: BEARER_MESSAGE_TYPE,
            token: 'test-token',
        });
        expect(targetOrigin).toBe('http://localhost:5173');
    });

    test('explicit allowedOrigins prop overrides useIslands() manifest', async () => {
        useIslandsMock.mockReturnValue([
            buildIsland('http://localhost:5173/'),
        ]);
        querySelectorSpy.mockReturnValue([
            buildIframe('http://localhost:5173/'),
        ] as unknown as NodeListOf<HTMLIFrameElement>);

        act(() => {
            setModuleBearer('test-token');
        });

        // Override excludes the iframe origin even though
        // the manifest would have included it.
        render(
            <BearerForwarder
                allowedOrigins={['http://other.example.com']}
            />,
        );

        await new Promise((r) => setTimeout(r, 0));

        expect(postMessageMock).not.toHaveBeenCalled();
    });

    test('is a no-op when manifest has not loaded (useIslands() returns null)', async () => {
        useIslandsMock.mockReturnValue(null);
        querySelectorSpy.mockReturnValue([
            buildIframe('http://localhost:5173/'),
        ] as unknown as NodeListOf<HTMLIFrameElement>);

        act(() => {
            setModuleBearer('test-token');
        });

        render(<BearerForwarder />);

        await new Promise((r) => setTimeout(r, 0));

        // Empty derived allow-list short-circuits before
        // the iframe scan.
        expect(querySelectorSpy).not.toHaveBeenCalled();
        expect(postMessageMock).not.toHaveBeenCalled();
    });

    test('re-emits when manifest resolves mid-flight', async () => {
        // First paint: manifest not loaded.
        useIslandsMock.mockReturnValue(null);
        querySelectorSpy.mockReturnValue([
            buildIframe('http://localhost:5173/'),
        ] as unknown as NodeListOf<HTMLIFrameElement>);

        act(() => {
            setModuleBearer('test-token');
        });

        const { rerender } = render(<BearerForwarder />);

        await new Promise((r) => setTimeout(r, 0));
        expect(postMessageMock).not.toHaveBeenCalled();

        // Manifest resolves after the initial mount.
        act(() => {
            useIslandsMock.mockReturnValue([
                buildIsland('http://localhost:5173/'),
            ]);
        });
        rerender(<BearerForwarder />);

        await waitFor(() => {
            expect(postMessageMock).toHaveBeenCalledTimes(1);
        });
        const [, targetOrigin] = postMessageMock.mock.calls[0];
        expect(targetOrigin).toBe('http://localhost:5173');
    });

    test('emits Bearer to a fresh iframe inserted AFTER mount (late navigate)', async () => {
        // Sign-in happens BEFORE the user navigates to the
        // /seashell/ iframe-bearing route (the bug fix's exact
        // timing). Set the cache now so the token-change
        // Effect has already posted to the (empty) DOM when
        // the render lands. Without the new MutationObserver-
        // driven re-emit, the user clicks "hello" inside the
        // freshly-mounted iframe and the SDK call would fail:
        // seashell's `getBearer()` returns null at click time.
        act(() => {
            setModuleBearer('test-token');
        });

        // Mount-time: no iframes in the DOM yet.
        querySelectorSpy.mockReturnValue(
            [] as unknown as NodeListOf<HTMLIFrameElement>,
        );

        render(
            <BearerForwarder
                allowedOrigins={['http://localhost:5173']}
            />,
        );

        // Bypass the empty-DOM dedupe: at this point nothing
        // should have been posted via the token-change Effect
        // (list is empty).
        await new Promise((r) => setTimeout(r, 0));
        expect(postMessageMock).not.toHaveBeenCalled();

        // The user navigates to /seashell/ now. Atoll's
        // <AtollIslandsRouter> mounts an <IslandMount>, which
        // appends a fresh <iframe> to <body>. The new
        // MutationObserver-driven useEffect should catch this
        // and re-emit the Bearer.
        const iframe = document.createElement('iframe');
        iframe.src = 'http://localhost:5173/';
        Object.defineProperty(iframe, 'contentWindow', {
            configurable: true,
            get: () => ({
                postMessage: postMessageMock,
                closed: false,
                // jsdom teardown closes each appended iframe's
                // window during the post-test cleanup pass;
                // stub `.close()` so the teardown doesn't
                // throw on this spy-shaped Window.
                close: vi.fn(),
            } as unknown as Window),
        });
        act(() => {
            document.body.appendChild(iframe);
        });

        await waitFor(() => {
            expect(postMessageMock).toHaveBeenCalledTimes(1);
        });

        const [message, targetOrigin] = postMessageMock.mock.calls[0];
        expect(message).toMatchObject({
            type: BEARER_MESSAGE_TYPE,
            token: 'test-token',
        });
        expect(
            typeof (message as { issuedAt: unknown }).issuedAt,
        ).toBe('number');
        expect(targetOrigin).toBe('http://localhost:5173');
    });

    test('observer-side re-emit skips iframes outside the allow-list', async () => {
        act(() => {
            setModuleBearer('test-token');
        });

        querySelectorSpy.mockReturnValue(
            [] as unknown as NodeListOf<HTMLIFrameElement>,
        );

        render(
            <BearerForwarder
                allowedOrigins={['http://localhost:5173']}
            />,
        );

        await new Promise((r) => setTimeout(r, 0));

        // Insert an iframe whose origin is NOT in the allow-list
        // (parent origin: foreign.example.com).
        const iframe = document.createElement('iframe');
        iframe.src = 'http://other.example.com/';
        Object.defineProperty(iframe, 'contentWindow', {
            configurable: true,
            get: () => ({
                postMessage: postMessageMock,
                closed: false,
                close: vi.fn(),
            } as unknown as Window),
        });
        act(() => {
            document.body.appendChild(iframe);
        });

        await new Promise((r) => setTimeout(r, 0));

        // No postMessage to a non-allow-listed origin.
        expect(postMessageMock).not.toHaveBeenCalled();
    });

    function requestFrom(source: unknown, origin: string): void {
        const event = new MessageEvent('message', {
            data: { type: 'archipelago:auth:bearer-request' },
            origin,
        });
        Object.defineProperty(event, 'source', { value: source });
        window.dispatchEvent(event);
    }

    test('replies to a bearer-request from an allow-listed iframe', async () => {
        const iframe = buildIframe('http://localhost:5173/');
        querySelectorSpy.mockReturnValue([
            iframe,
        ] as unknown as NodeListOf<HTMLIFrameElement>);
        act(() => {
            setModuleBearer('pull-token');
        });
        render(
            <BearerForwarder allowedOrigins={['http://localhost:5173']} />,
        );
        await waitFor(() => {
            expect(postMessageMock).toHaveBeenCalledTimes(1);
        });
        postMessageMock.mockClear();
        requestFrom(iframe.contentWindow, 'http://localhost:5173');
        expect(postMessageMock).toHaveBeenCalledTimes(1);
        expect(postMessageMock.mock.calls[0][0]).toMatchObject({
            type: BEARER_MESSAGE_TYPE,
            token: 'pull-token',
        });
        expect(postMessageMock.mock.calls[0][1]).toBe('http://localhost:5173');
    });

    test('ignores a bearer-request from a non-allow-listed origin or unknown source', async () => {
        const iframe = buildIframe('http://localhost:5173/');
        querySelectorSpy.mockReturnValue([
            iframe,
        ] as unknown as NodeListOf<HTMLIFrameElement>);
        act(() => {
            setModuleBearer('pull-token');
        });
        render(
            <BearerForwarder allowedOrigins={['http://localhost:5173']} />,
        );
        await waitFor(() => {
            expect(postMessageMock).toHaveBeenCalledTimes(1);
        });
        postMessageMock.mockClear();
        requestFrom(iframe.contentWindow, 'http://evil.example');
        requestFrom({ postMessage: postMessageMock }, 'http://localhost:5173');
        expect(postMessageMock).not.toHaveBeenCalled();
    });
});
