        import { defineConfig } from '@hey-api/openapi-ts';

        // Auto-provisioned by archipelago.react-openapi-client.
        // Edit freely; the provisioner only writes this file when
        // it does not already exist.
        export default defineConfig({
          inputs: {
            default: '../spring-service/build/openapi/openapi.json',
          },
          output: 'src/api/generated',
          plugins: [
            '@hey-api/typescript',
'@hey-api/sdk',
'@hey-api/tanstack-query',
          ],
        });

