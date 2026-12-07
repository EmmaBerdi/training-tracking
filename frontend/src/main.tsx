import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import './styles/global.scss';
import { App } from './App';
import { AuthProvider } from './auth/AuthProvider';
import { loadTelemetry } from './telemetry';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <AuthProvider>
      <App />
    </AuthProvider>
  </StrictMode>,
);

// Checked here, where the build can fold it: a build without an endpoint leaves the SDK chunk out.
if (import.meta.env.VITE_OTLP_ENDPOINT) void loadTelemetry(import.meta.env.VITE_OTLP_ENDPOINT);
