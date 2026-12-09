import { defineConfig } from '@playwright/test';

// Runs against the Pi stack started by `npm run e2e:up` (deploy/docker-compose.e2e.yml), not the
// dev server: nginx's /api proxy and security headers are part of what the smoke test covers.
export default defineConfig({
  testDir: 'e2e',
  forbidOnly: !!process.env.CI,
  reporter: process.env.CI ? [['github'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: 'http://localhost:8095',
    browserName: 'chromium',
    viewport: { width: 390, height: 844 },
    trace: 'retain-on-failure',
  },
});
