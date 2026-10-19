// IslandMountSandbox.ts — the IframeSandboxToken type +
// the DEFAULT_SANDBOX array used by `<IslandMount>` (the
// atoll-shape iframe-mount component). Lifted to
// `core/react/atoll/src/` from
// `examples/pacific-atoll/atoll-react-ui/src/shell/
//  IslandMountSandbox.ts` per the data-driven shell
// extraction plan (Pass B).
//
// The tokens type is open to extension (the union literal
// is `IframeSandboxToken`, the runtime default is
// `['allow-scripts', 'allow-same-origin']`).
//
// The default omits `allow-top-navigation` deliberately:
// the SPA boots an iframe that hosts the island's page;
// the island must NOT navigate the top frame out of the
// atoll. `allow-popups-to-escape-sandbox` is implicitly
// off. (Session J line 121.)

export type IframeSandboxToken =
    | 'allow-scripts'
    | 'allow-same-origin'
    | 'allow-forms'
    | 'allow-popups'
    | 'allow-modals'
    | 'allow-presentation';

export const DEFAULT_SANDBOX: ReadonlyArray<IframeSandboxToken> = [
    'allow-scripts',
    'allow-same-origin',
];