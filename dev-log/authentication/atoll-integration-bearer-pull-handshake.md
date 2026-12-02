# Bearer pull handshake (atoll → iframe 401 fix)

## Summary

Symptom: after signing in at the atoll, seashell's hello button (inside the iframe) got 401. Cause: the atoll's push of the Bearer fires on token change / iframe insertion, before the island SPA has registered its `message` listener (it boots after `getGoogleAuthConfig()`), and `lastSentRef` prevents re-sends, so the island's `getBearer()` stayed null. Fix: island-side receiver now posts `archipelago:auth:bearer-request` to its parent on mount (framed + non-empty allow-list only); the atoll sender replies with the current token to allow-listed iframe sources. Tests added (receiver 2, sender 2); existing receiver stub parent gained `postMessage`. Not verified live; needs atoll + seashell SPA rebuild and redeploy to dev-proxy. 3 unrelated failures exist in `core/react/authentication/google` tests (files untouched).

## Recommended next steps

- Rebuild/redeploy both SPAs, sign in at the atoll, open seashell, click hello; confirm `Authorization` header and 200.
- Look at the 3 failing `google/` tests separately.
- Token expiry/refresh (~1h) is still out of scope.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/react/authentication/src/usePostMessageReceiver.tsx` | 2026-01-12 | Add request message type + send request on mount |
| `core/react/authentication/src/index.ts` | 2026-01-12 | Export new type/const |
| `core/react/authentication/src/test/usePostMessageReceiver.test.tsx` | 2026-01-12 | Parent stub postMessage; 2 handshake tests |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx` | 2026-01-12 | Reply listener for bearer-request |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.test.tsx` | 2026-01-12 | 2 reply tests |
| `documentation/architecture/auth-bearer-across-iframe.md` | 2026-01-12 | Pull handshake section |
| `dev-log/authentication/atoll-integration-bearer-pull-handshake.md` | 2026-01-12 | This file |
