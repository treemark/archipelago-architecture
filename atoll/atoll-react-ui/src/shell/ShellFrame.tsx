// Frame chrome for the master shell. Renders the top bar, navigation, alert
// strip, and the slot where island remotes mount. Concrete implementation
// lives in the islands once atoll-pulumi publishes their remoteEntry URLs.
export function ShellFrame() {
  return (
    <div className="atoll-shell">
      <header className="atoll-topbar">Atoll</header>
      <aside className="atoll-sidenav" />
      <main className="atoll-content" />
    </div>
  );
}
