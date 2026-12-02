// src/auth/SignInShell.tsx — per-master-plan (b2)
// standalone-mode chrome for the seashell-island
// example SPA. Halts at the `<GoogleSignInButton>`
// bound to the framework's auth-google provider; the
// direct IdP round-trip fires from inside. On a
// successful sign-in (`useAuth().user` flips from
// `null` to non-null), clears the document hash back
// to `''` so the home page's route handler renders the
// landing view. A failed sign-in leaves the hash on
// `'signin'`; the GIS overlay surfaces the visible
// error.
//
// Why per-consumer (not in `core/`):
//   - The master-plan (b2) decision (see
//     `dev-log/authentication/authentication-atoll-integration-plan.md`
//     §G → §"Standalone fallback") is to keep the
//     standalone-fallback chrome concrete per-example.
//     (b3) adopting `:core:react:routing` was rejected
//     as a router-engine swap (out of scope for the auth
//     work).
//   - The chrome is ~30 lines of layout + copy, not a
//     library contract — there's nothing for downstream
//     consumers to share.
//
// What mounts it:
// `HomePage.tsx` (this same module) renders
// `<SignInShell />` when the route hash is `'signin'`
// OR (when standalone) `''` + no signed-in user. In
// iframe-mounted mode, the parent atoll owns the sign-in
// round-trip, so the home page renders `<Landing />`
// without `<SignInShell />` until the atoll forwards a
// Bearer via postMessage and the framework's
// `<BearerMessageReceiver>` populates the auth cache.

import { useEffect } from 'react';
import { useAuth } from 'archipelago-architecture-core-react-authentication';
import { GoogleSignInButton } from 'archipelago-architecture-core-react-authentication-google';

export function SignInShell(): React.ReactElement {
    const { user } = useAuth();

    // Hash-clear on successful sign-in. We only touch the
    // hash when `user` transitions from `null` to a real
    // identity (the `useEffect` dependency). The GIS
    // overlay handles the visible error on a failed
    // sign-in and the user stays on `'signin'`.
    useEffect(() => {
        if (user !== null && window.location.hash !== '') {
            window.location.hash = '';
        }
    }, [user]);

    return (
        <section className="seashell-signin-shell" aria-label="Sign in">
            <h2>Sign in required</h2>
            <p>
                Sign in with Google to access the
                seashell-island panels. The returned ID-token
                Bearer is held in the framework's auth cache
                and used for all subsequent BFF calls.
            </p>
            <GoogleSignInButton
                className="seashell-signin-shell__button"
                label="Sign in with Google"
            />
        </section>
    );
}
