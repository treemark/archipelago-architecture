// usePostMessageReceiver.test.tsx — Vitest suite for the
// island-side half of the Bearer-across-iframe protocol.
// jsdom's `MessageEvent` constructor accepts `origin` in
// the init dict; `source` is read-only but is overridable
// via `Object.defineProperty`. The suite stubs
// `window.parent` so the receiver's source-check passes;
// each case dispatches a freshly-built `MessageEvent` on
// `window` and asserts on the module-level Bearer cache.

import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render } from '@testing-library/react';
import {
    BearerMessageReceiver,
    BEARER_MESSAGE_TYPE,
} from '../usePostMessageReceiver';
import {
    __resetBearerCacheForTests,
    getBearer,
} from '../AuthContext';

const PARENT_ORIGIN = 'http://localhost:5174';
const OTHER_ORIGIN = 'http://localhost:9000';

/**
 * Stubs `window.parent` so the receiver's
 * `event.source === window.parent` check accepts events
 * we dispatch ourselves.
 */
function stubParent(): Window {
    const parent = { postMessage: vi.fn() } as unknown as Window;
    Object.defineProperty(window, 'parent', {
        configurable: true,
        value: parent,
    });
    return parent;
}

function restoreParent(): void {
    Object.defineProperty(window, 'parent', {
        configurable: true,
        value: null,
    });
}

/**
 * Dispatch a `MessageEvent` on `window` whose `source` is
 * the previously-stubbed `window.parent`. `origin` and
 * `data` come from the test case.
 */
function postToWindow(
    parent: Window,
    origin: string,
    data: unknown,
): void {
    const event = new MessageEvent('message', { data, origin });
    Object.defineProperty(event, 'source', {
        configurable: true,
        value: parent,
    });
    window.dispatchEvent(event);
}

function bearerMessage(
    token: string | null,
    issuedAt: number = 1234567890,
): unknown {
    return {
        type: BEARER_MESSAGE_TYPE,
        token,
        issuedAt,
    };
}

describe('usePostMessageReceiver', () => {
    let parent: Window;

    beforeEach(() => {
        __resetBearerCacheForTests();
        parent = stubParent();
    });

    afterEach(() => {
        restoreParent();
        vi.restoreAllMocks();
    });

    it('accepts a Bearer from an allow-listed parent and writes it to the cache', () => {
        render(
            <BearerMessageReceiver
                allowedOrigins={[PARENT_ORIGIN]}
            />,
        );
        postToWindow(parent, PARENT_ORIGIN, bearerMessage('test-token-1'));
        expect(getBearer()).toBe('test-token-1');
    });

    it('drops a message from a non-allow-listed origin', () => {
        render(
            <BearerMessageReceiver
                allowedOrigins={[PARENT_ORIGIN]}
            />,
        );
        postToWindow(parent, OTHER_ORIGIN, bearerMessage('attacker-token'));
        expect(getBearer()).toBeNull();
    });

    it('drops a message whose source is not window.parent', () => {
        const stranger = {} as Window;
        render(
            <BearerMessageReceiver
                allowedOrigins={[PARENT_ORIGIN]}
            />,
        );
        postToWindow(stranger, PARENT_ORIGIN, bearerMessage('attacker-token'));
        expect(getBearer()).toBeNull();
    });

    it('drops a message whose type discriminator does not match', () => {
        render(
            <BearerMessageReceiver
                allowedOrigins={[PARENT_ORIGIN]}
            />,
        );
        postToWindow(parent, PARENT_ORIGIN, {
            type: 'archipelago:not-auth',
            token: 'x',
            issuedAt: 1,
        });
        expect(getBearer()).toBeNull();
    });

    it('drops a message whose data is not an object', () => {
        render(
            <BearerMessageReceiver
                allowedOrigins={[PARENT_ORIGIN]}
            />,
        );
        postToWindow(parent, PARENT_ORIGIN, 'just a string');
        expect(getBearer()).toBeNull();
    });

    it('drops a message whose data is null', () => {
        render(
            <BearerMessageReceiver
                allowedOrigins={[PARENT_ORIGIN]}
            />,
        );
        postToWindow(parent, PARENT_ORIGIN, null);
        expect(getBearer()).toBeNull();
    });

    it('drops a message whose issuedAt is missing', () => {
        render(
            <BearerMessageReceiver
                allowedOrigins={[PARENT_ORIGIN]}
            />,
        );
        postToWindow(parent, PARENT_ORIGIN, {
            type: BEARER_MESSAGE_TYPE,
            token: 'x',
        });
        expect(getBearer()).toBeNull();
    });

    it('drops a message whose token is not a string-or-null', () => {
        render(
            <BearerMessageReceiver
                allowedOrigins={[PARENT_ORIGIN]}
            />,
        );
        postToWindow(parent, PARENT_ORIGIN, {
            type: BEARER_MESSAGE_TYPE,
            token: 42,
            issuedAt: 1,
        });
        expect(getBearer()).toBeNull();
    });

    it('writes `null` Bearer on sign-out (token: null postMessage)', () => {
        render(
            <BearerMessageReceiver
                allowedOrigins={[PARENT_ORIGIN]}
            />,
        );
        postToWindow(parent, PARENT_ORIGIN, bearerMessage('first'));
        expect(getBearer()).toBe('first');
        postToWindow(parent, PARENT_ORIGIN, bearerMessage(null));
        expect(getBearer()).toBeNull();
    });

    it('cleans up the listener on unmount (no writes after unmount)', () => {
        const { unmount } = render(
            <BearerMessageReceiver
                allowedOrigins={[PARENT_ORIGIN]}
            />,
        );
        postToWindow(parent, PARENT_ORIGIN, bearerMessage('first'));
        expect(getBearer()).toBe('first');
        unmount();
        postToWindow(parent, PARENT_ORIGIN, bearerMessage('second'));
        expect(getBearer()).toBe('first');
    });

    it('empty allow-list is a safe no-op (handler drops before any writes)', () => {
        render(<BearerMessageReceiver allowedOrigins={[]} />);
        postToWindow(parent, PARENT_ORIGIN, bearerMessage('x'));
        expect(getBearer()).toBeNull();
    });
    it('asks the parent for the Bearer on mount (pull handshake)', () => {
        const parent = stubParent();
        const postMessage = vi.fn();
        (parent as unknown as { postMessage: unknown }).postMessage =
            postMessage;
        render(<BearerMessageReceiver allowedOrigins={[PARENT_ORIGIN]} />);
        expect(postMessage).toHaveBeenCalledWith(
            { type: 'archipelago:auth:bearer-request' },
            PARENT_ORIGIN,
        );
    });

    it('does not send a request with an empty allow-list', () => {
        const parent = stubParent();
        const postMessage = vi.fn();
        (parent as unknown as { postMessage: unknown }).postMessage =
            postMessage;
        render(<BearerMessageReceiver allowedOrigins={[]} />);
        expect(postMessage).not.toHaveBeenCalled();
    });
});
