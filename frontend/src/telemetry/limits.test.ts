import { afterEach, describe, expect, it, vi } from 'vitest';
import { ExportResultCode, type ExportResult } from '@opentelemetry/core';
import { capCalls, dropWhenOffline } from './limits';

function fakeExporter() {
  return {
    sent: [] as number[][],
    export(items: number[], done: (result: ExportResult) => void) {
      this.sent.push(items);
      done({ code: ExportResultCode.SUCCESS });
    },
    shutdown: vi.fn(),
  };
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('dropWhenOffline', () => {
  it('sends the prepared batch while online', () => {
    vi.stubGlobal('navigator', { onLine: true });
    const exporter = dropWhenOffline(fakeExporter(), (items: number[]) => items.map((n) => n * 2));
    const done = vi.fn();

    exporter.export([1, 2], done);

    expect(exporter.sent).toEqual([[2, 4]]);
    expect(done).toHaveBeenCalledWith({ code: ExportResultCode.SUCCESS });
  });

  it('drops the batch at once while offline', () => {
    vi.stubGlobal('navigator', { onLine: false });
    const exporter = dropWhenOffline(fakeExporter());
    const done = vi.fn();

    exporter.export([1], done);

    expect(exporter.sent).toEqual([]);
    expect(done).toHaveBeenCalledWith({ code: ExportResultCode.FAILED });
  });

  it('keeps the exporter’s other methods', () => {
    const inner = fakeExporter();

    expect(dropWhenOffline(inner).shutdown).toBe(inner.shutdown);
  });
});

describe('capCalls', () => {
  it('passes the first calls through and ignores the rest', () => {
    const report = vi.fn();
    const capped = capCalls(2, report);

    capped('a');
    capped('b');
    capped('c');

    expect(report.mock.calls).toEqual([['a'], ['b']]);
  });
});
