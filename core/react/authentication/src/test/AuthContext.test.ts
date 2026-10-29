// `AuthContext.test.ts` — module-level Bearer cache tests.
// The cache is the SDK-agnostic channel between the
// `:core:react:authentication:<idp>` siblings and the
// consumer's Bearer-injection middleware. These tests cover
// the contract documented in `README.md` §"Public surface".

import { describe, it, expect, beforeEach } from 'vitest';
import {
    getBearer,
    setBearer,
    subscribeBearer,
    __resetBearerCacheForTests,
} from '../AuthContext';

describe('AuthContext (module-level Bearer cache)', () => {
    beforeEach(() => {
        __resetBearerCacheForTests();
    });

    it('returns null initially', () => {
        expect(getBearer()).toBeNull();
    });

    it('setBearer() caches the token and all subscribers fire', () => {
        const a: Array<string | null> = [];
        const b: Array<string | null> = [];
        subscribeBearer((t) => a.push(t));
        subscribeBearer((t) => b.push(t));
        setBearer('tok-1');
        expect(getBearer()).toBe('tok-1');
        expect(a).toEqual(['tok-1']);
        expect(b).toEqual(['tok-1']);
    });

    it('setBearer(null) clears the cache', () => {
        setBearer('tok-1');
        const calls: Array<string | null> = [];
        subscribeBearer((t) => calls.push(t));
        setBearer(null);
        expect(getBearer()).toBeNull();
        expect(calls).toEqual([null]);
    });

    it('setBearer() with the same value does not notify', () => {
        setBearer('tok-1');
        const calls: Array<string | null> = [];
        subscribeBearer((t) => calls.push(t));
        setBearer('tok-1');
        expect(calls).toEqual([]);
    });

    it('subscribe() does not fire immediately; consumers call getBearer() for the initial snapshot', () => {
        setBearer('tok-1');
        const calls: Array<string | null> = [];
        subscribeBearer((t) => calls.push(t));
        expect(calls).toEqual([]);
        expect(getBearer()).toBe('tok-1');
    });

    it('the unsubscribe returned by subscribe() drops the subscriber', () => {
        const calls: Array<string | null> = [];
        const unsubscribe = subscribeBearer((t) => calls.push(t));
        unsubscribe();
        setBearer('tok-2');
        expect(calls).toEqual([]);
    });

    it('subscriber errors do not crash the cache or other subscribers', () => {
        subscribeBearer(() => {
            throw new Error('boom');
        });
        const calls: Array<string | null> = [];
        subscribeBearer((t) => calls.push(t));
        expect(() => setBearer('tok-1')).not.toThrow();
        expect(calls).toEqual(['tok-1']);
    });
});
