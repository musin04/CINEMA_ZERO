import {cloudflareTest} from '@cloudflare/vitest-plugin';
import {defineConfig} from 'vitest/config';

export default defineConfig({
  plugins:[cloudflareTest({wrangler:{configPath:'./wrangler.jsonc'},
    miniflare:{bindings:{PUBLIC_ORIGIN:'https://cinema.example',CZ_ENROLLMENT_KEY:'e'.repeat(48),CZ_STATE_SECRET:'s'.repeat(48),CZ_MIGRATION_KEY:'m'.repeat(48)}}})],
  test:{include:['test/*.spec.mjs'],testTimeout:45000}
});
