        import { defineConfig } from '@hey-api/openapi-ts';

        // Auto-provisioned by archipelago.react-openapi-client.
        // Edit freely; the provisioner only writes this file when
        // it does not already exist.
        //
        // Bug 7 fix (2026-08-19): the v0.66+ CLI config schema
        // is `input: '<path>'` (a single string). The
        // `inputs: { name: '...' }` map shape used by v0.99+ /
        // v1.x is NOT understood by v0.66.7 and produces
        // `missing input` errors. The `client` field is
        // supplied via the `-c` CLI flag in the `generate:api`
        // npm script (see package.json) because v0.66.7's
        // config-file loader does not propagate the `client`
        // field reliably.
        export default defineConfig({
          input: '../spring-service/build/openapi/openapi.json',
          output: 'src/api/generated',
          plugins: [
            '@hey-api/typescript',
'@hey-api/sdk',
'@tanstack/react-query',
          ],
        });

