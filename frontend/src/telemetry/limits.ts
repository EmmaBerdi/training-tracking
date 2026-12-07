import { ExportResultCode, type ExportResult } from '@opentelemetry/core';

type Done = (result: ExportResult) => void;

interface Exporter {
  export(items: never, done: Done): void;
}

/** What an exporter takes in one call: spans, metrics or log records. */
type Batch<E extends Exporter> = Parameters<E['export']>[0];

const DROPPED: ExportResult = { code: ExportResultCode.FAILED };

/**
 * `exporter`, but offline a batch is dropped at once instead of retried: telemetry must never queue
 * up next to the offline log queue (#25), and nothing is kept for later. Online, `prepare` runs on
 * the batch first. The exporter keeps its other methods, which the SDK's readers call.
 */
export function dropWhenOffline<E extends Exporter>(
  exporter: E,
  prepare: (items: Batch<E>) => Batch<E> = (items) => items,
): E {
  const send = exporter.export.bind(exporter) as (items: Batch<E>, done: Done) => void;
  const guarded = (items: Batch<E>, done: Done) =>
    navigator.onLine ? send(prepare(items), done) : done(DROPPED);
  exporter.export = guarded as E['export'];
  return exporter;
}

/** `report`, called through for the first `max` calls only; the rest are ignored. */
export function capCalls<A extends unknown[]>(
  max: number,
  report: (...args: A) => void,
): (...args: A) => void {
  let calls = 0;
  return (...args) => {
    if (calls++ < max) report(...args);
  };
}
