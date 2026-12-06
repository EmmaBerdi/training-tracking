import { afterEach, describe, expect, it, vi } from 'vitest';
import { loadTelemetry } from './index';

const sdk = vi.hoisted(() => ({ loaded: false, startTelemetry: vi.fn() }));

vi.mock('./sdk', () => {
  sdk.loaded = true;
  return { startTelemetry: sdk.startTelemetry };
});

afterEach(() => {
  sdk.startTelemetry.mockReset();
});

describe('loadTelemetry', () => {
  it.each([undefined, ''])(
    'neither loads nor starts the SDK without an endpoint (%j)',
    async (endpoint) => {
      await loadTelemetry(endpoint);

      expect(sdk.loaded).toBe(false);
      expect(sdk.startTelemetry).not.toHaveBeenCalled();
    },
  );

  it('starts the SDK with the endpoint', async () => {
    await loadTelemetry('/otlp');

    expect(sdk.startTelemetry).toHaveBeenCalledWith('/otlp');
  });

  it('swallows a failure to start', async () => {
    sdk.startTelemetry.mockImplementation(() => {
      throw new Error('boom');
    });

    await expect(loadTelemetry('/otlp')).resolves.toBeUndefined();
  });
});
