import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { federation } from '@module-federation/vite';

// atoll-react-ui is the Module Federation HOST.
// It does NOT expose components; it consumes remotes from other islands.
// Per docs/architecture/archipelago-frontend-architecture.md the host declares
// the remotes it wants to mount; in production these URLs are resolved at
// runtime from the atoll-pulumi stack's SSM Parameter Store exports.
//
// `federationShared` is the bundler-neutral singleton map. It should eventually
// live in core/core-react-lib (see dev-log/atoll-scaffolding.md).
const federationShared = {
  react: { singleton: true, requiredVersion: '^18.0.0' },
  'react-dom': { singleton: true, requiredVersion: '^18.0.0' },
};

export default defineConfig({
  plugins: [
    react(),
    federation({
      name: 'atoll',
      filename: 'remoteEntry.js',
      remotes: {
        // Example — populated at deploy time from atoll-pulumi outputs:
        // exampleIsland: 'https://cdn.example/islands/example/remoteEntry.js',
      },
      shared: federationShared,
    }),
  ],
  build: {
    // Required for Module Federation's async container initialisation
    target: 'chrome89',
    modulePreload: { polyfill: false },
  },
  server: {
    port: 3000,
    cors: true,
  },
});
