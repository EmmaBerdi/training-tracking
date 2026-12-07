import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

export default defineConfig({
  // Relative asset paths, so the same build works at a domain root or under a sub-path.
  base: './',
  server: {
    port: 5500,
    // Only used by a dev run with VITE_API_BASE=/api VITE_OTLP_ENDPOINT=/otlp, which serves app, API
    // and telemetry from one origin as nginx does on the Pi, so browser traces reach the backend's
    // (docs/SETUP.md). 4318 is the observability profile's otel-lgtm.
    proxy: {
      '/api': 'http://localhost:8080',
      '/otlp': {
        target: 'http://localhost:4318',
        rewrite: (path) => path.replace(/^\/otlp/, ''),
      },
    },
  },
  plugins: [
    react(),
    VitePWA({
      registerType: 'autoUpdate',
      includeAssets: ['icon-180.png'],
      manifest: {
        name: 'Training',
        short_name: 'Training',
        lang: 'de',
        start_url: '.',
        scope: '.',
        display: 'standalone',
        orientation: 'portrait',
        background_color: '#17171A',
        theme_color: '#17171A',
        icons: [
          { src: 'icon-192.png', sizes: '192x192', type: 'image/png' },
          { src: 'icon-512.png', sizes: '512x512', type: 'image/png' },
          {
            src: 'icon-512-maskable.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'maskable',
          },
        ],
      },
    }),
  ],
  test: {
    include: ['src/**/*.test.ts'],
  },
});
