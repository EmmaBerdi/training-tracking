/**
 * Loads and starts browser telemetry when the build names an OTLP endpoint (`VITE_OTLP_ENDPOINT`,
 * "/otlp" on the Pi). Without one it does nothing, and the SDK isn't even part of the build. The
 * SDK is a chunk of its own, fetched after the first render, and any failure is swallowed.
 */
export function loadTelemetry(endpoint: string | undefined): Promise<void> {
  if (!endpoint) return Promise.resolve();
  return import('./sdk').then(({ startTelemetry }) => startTelemetry(endpoint)).catch(() => {});
}
