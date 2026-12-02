import { describe, expect, test } from 'vitest';
import { API_BASE, apiPath } from './apiBase';

describe('apiBase', () => {
    test('API_BASE has no trailing slash', () => {
        expect(API_BASE.endsWith('/')).toBe(false);
    });

    test('apiPath prefixes the base to an absolute BFF path', () => {
        expect(apiPath('/api/hello')).toBe(`${API_BASE}/api/hello`);
    });
});
