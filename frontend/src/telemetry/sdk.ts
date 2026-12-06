import { SeverityNumber, context, propagation, trace } from '@opentelemetry/api';
import {
  ExportResultCode,
  W3CTraceContextPropagator,
  type ExportResult,
} from '@opentelemetry/core';
import { OTLPLogExporter } from '@opentelemetry/exporter-logs-otlp-http';
import {
  AggregationTemporalityPreference,
  OTLPMetricExporter,
} from '@opentelemetry/exporter-metrics-otlp-http';
import { OTLPTraceExporter } from '@opentelemetry/exporter-trace-otlp-http';
import { registerInstrumentations } from '@opentelemetry/instrumentation';
import { DocumentLoadInstrumentation } from '@opentelemetry/instrumentation-document-load';
import { FetchInstrumentation } from '@opentelemetry/instrumentation-fetch';
import { defaultResource, resourceFromAttributes } from '@opentelemetry/resources';
import {
  BatchLogRecordProcessor,
  LoggerProvider,
  type ReadableLogRecord,
} from '@opentelemetry/sdk-logs';
import {
  MeterProvider,
  PeriodicExportingMetricReader,
  type ResourceMetrics,
} from '@opentelemetry/sdk-metrics';
import {
  BatchSpanProcessor,
  StackContextManager,
  TracerProvider,
  type ReadableSpan,
} from '@opentelemetry/sdk-trace';
import { onCLS, onFCP, onINP, onLCP, onTTFB, type Metric } from 'web-vitals';
import { apiBase } from '../api/base';
import { errorAttributes, scrubSpan } from './scrub';

const SERVICE_NAME = 'training-frontend';
const METRIC_EXPORT_INTERVAL_MS = 60_000;
/** Small batches stay under the 64 KB keepalive budget, so a flush on pagehide still gets out. */
const MAX_EXPORT_BATCH = 64;
const MAX_QUEUE = 512;
/** An error loop must not flood the endpoint; past this, a page load reports no more errors. */
const MAX_ERRORS_PER_PAGE = 20;

const ERROR_BODY = {
  uncaught: 'Uncaught error',
  unhandledRejection: 'Unhandled promise rejection',
} as const;

const DROPPED: ExportResult = { code: ExportResultCode.FAILED };

// Offline, a batch is dropped at once instead of retried: telemetry must never queue up next to
// the offline log queue (#25), and nothing is kept for later.

class SpanExporter extends OTLPTraceExporter {
  override export(spans: ReadableSpan[], done: (result: ExportResult) => void): void {
    if (!navigator.onLine) return done(DROPPED);
    super.export(spans.map(scrubSpan), done);
  }
}

class MetricExporter extends OTLPMetricExporter {
  override export(metrics: ResourceMetrics, done: (result: ExportResult) => void): void {
    if (!navigator.onLine) return done(DROPPED);
    super.export(metrics, done);
  }
}

class LogExporter extends OTLPLogExporter {
  override export(logs: ReadableLogRecord[], done: (result: ExportResult) => void): void {
    if (!navigator.onLine) return done(DROPPED);
    super.export(logs, done);
  }
}

function escapeRegExp(text: string): string {
  return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/** Seconds, with the "good" and "poor" thresholds of web.dev as bucket boundaries. */
const LOAD_BUCKETS = [0.1, 0.25, 0.5, 0.8, 1, 1.8, 2.5, 3, 4, 6, 10];
const INP_BUCKETS = [0.05, 0.1, 0.2, 0.3, 0.5, 1, 2];
const CLS_BUCKETS = [0.01, 0.05, 0.1, 0.15, 0.25, 0.5, 1];

/**
 * Starts tracing of fetches to the API and of the document load, Web Vitals as metrics and
 * uncaught errors as logs, all sent to `endpoint` over OTLP/HTTP. Never throws: telemetry that
 * can't start leaves the app as it is.
 */
export function startTelemetry(endpoint: string): void {
  try {
    const url = (signal: string) => new URL(`${endpoint}/v1/${signal}`, location.href).href;
    const resource = defaultResource().merge(
      resourceFromAttributes({
        'service.name': SERVICE_NAME,
        'service.version': import.meta.env.VITE_APP_VERSION || 'dev',
      }),
    );

    const tracerProvider = new TracerProvider({
      resource,
      spanProcessors: [
        new BatchSpanProcessor({
          exporter: new SpanExporter({ url: url('traces') }),
          maxExportBatchSize: MAX_EXPORT_BATCH,
          maxQueueSize: MAX_QUEUE,
        }),
      ],
    });
    context.setGlobalContextManager(new StackContextManager().enable());
    propagation.setGlobalPropagator(new W3CTraceContextPropagator());
    trace.setGlobalTracerProvider(tracerProvider);

    // Only API calls are traced, and only same-origin ones get a traceparent (the instrumentation
    // never sends one cross-origin unless told to). Static files and the OTLP uploads stay out.
    const apiRoot = new URL(`${apiBase()}/`, location.href).href;
    registerInstrumentations({
      tracerProvider,
      instrumentations: [
        new DocumentLoadInstrumentation(),
        new FetchInstrumentation({ ignoreUrls: [new RegExp(`^(?!${escapeRegExp(apiRoot)})`)] }),
      ],
    });

    const meterProvider = new MeterProvider({
      resource,
      readers: [
        new PeriodicExportingMetricReader({
          // Delta: every page load is a short-lived writer, and the collector adds them up into
          // one cumulative series (delta_to_cumulative in deploy/otel-collector.yaml).
          exporter: new MetricExporter({
            url: url('metrics'),
            temporalityPreference: AggregationTemporalityPreference.DELTA,
          }),
          exportIntervalMillis: METRIC_EXPORT_INTERVAL_MS,
        }),
      ],
    });
    const meter = meterProvider.getMeter(SERVICE_NAME);
    const vital = (
      report: (callback: (metric: Metric) => void) => void,
      name: string,
      unit: string,
      buckets: number[],
      scale: number,
    ) => {
      const histogram = meter.createHistogram(`browser.web_vitals.${name}`, {
        unit,
        advice: { explicitBucketBoundaries: buckets },
      });
      report((metric) => histogram.record(metric.value / scale));
    };
    vital(onLCP, 'lcp', 's', LOAD_BUCKETS, 1000);
    vital(onFCP, 'fcp', 's', LOAD_BUCKETS, 1000);
    vital(onTTFB, 'ttfb', 's', LOAD_BUCKETS, 1000);
    vital(onINP, 'inp', 's', INP_BUCKETS, 1000);
    vital(onCLS, 'cls', '1', CLS_BUCKETS, 1);

    const loggerProvider = new LoggerProvider({
      resource,
      processors: [
        new BatchLogRecordProcessor({
          exporter: new LogExporter({ url: url('logs') }),
          maxExportBatchSize: MAX_EXPORT_BATCH,
          maxQueueSize: MAX_QUEUE,
        }),
      ],
    });
    const logger = loggerProvider.getLogger(SERVICE_NAME);
    let errorsReported = 0;
    const reportError = (body: string, error: unknown) => {
      if (errorsReported++ >= MAX_ERRORS_PER_PAGE) return;
      logger.emit({
        severityNumber: SeverityNumber.ERROR,
        severityText: 'ERROR',
        body,
        attributes: errorAttributes(error),
      });
    };
    window.addEventListener('error', (event) => reportError(ERROR_BODY.uncaught, event.error));
    window.addEventListener('unhandledrejection', (event) =>
      reportError(ERROR_BODY.unhandledRejection, event.reason),
    );

    // Whatever is still batched goes out as the page is hidden or left; the exporters send with
    // fetch keepalive, which outlives the page. Not every navigation fires visibilitychange, so
    // pagehide too. web-vitals reports CLS and INP from a capturing listener on window, which runs
    // before this one on document, so the flush carries them.
    const flush = () => {
      for (const provider of [tracerProvider, meterProvider, loggerProvider]) {
        provider.forceFlush().catch(() => {});
      }
    };
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'hidden') flush();
    });
    window.addEventListener('pagehide', flush);
  } catch {
    // Telemetry is optional; the app runs the same without it.
  }
}
