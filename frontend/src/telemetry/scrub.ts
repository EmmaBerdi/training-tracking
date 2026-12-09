import { SpanKind, type Attributes } from '@opentelemetry/api';
import type { ReadableSpan } from '@opentelemetry/sdk-trace';

const CALENDAR_FEED_PATH = /^\/api\/calendar\/[^/]+\.ics$/;
const CALENDAR_FEED_TEMPLATE = '/api/calendar/{token}.ics';
/** Path segments written by hand in the app and the API: lowercase words joined by - or . */
const STATIC_SEGMENT = /^[a-z]+(?:[-.][a-z]+)*$/;
const ID_PLACEHOLDER = '{id}';

/**
 * The path of `url` as a route template, without query string or fragment. Every segment that
 * isn't a plain word becomes `{id}`: since #115 resource paths carry UUIDs, which identify a user
 * and would make one span name per row. The calendar feed's path is its secret token.
 */
export function urlTemplate(url: string): string {
  let path: string;
  try {
    path = new URL(url, 'http://relative.invalid').pathname;
  } catch {
    return ID_PLACEHOLDER;
  }
  if (CALENDAR_FEED_PATH.test(path)) return CALENDAR_FEED_TEMPLATE;
  return path
    .split('/')
    .map((segment) => (segment === '' || STATIC_SEGMENT.test(segment) ? segment : ID_PLACEHOLDER))
    .join('/');
}

/**
 * The only span attributes that leave the browser. The instrumentations also record the full URL
 * (query string, the `#invite=` or `#restore=` token of the document) and the user agent; anything
 * not listed here is dropped, so a new attribute in an SDK update can't slip through unnoticed.
 */
const SPAN_ATTRIBUTE_ALLOW_LIST = new Set([
  'http.request.method',
  'http.request.method_original',
  'http.request.body.size',
  'http.response.status_code',
  'error.type',
  'server.address',
  'server.port',
  'url.template',
]);
const URL_ATTRIBUTE = 'url.full';
const METHOD_ATTRIBUTE = 'http.request.method';

/**
 * `span` with only allow-listed attributes, its URL as `url.template`, a fetch named by it, and its
 * events and links without attributes.
 */
export function scrubSpan(span: ReadableSpan): ReadableSpan {
  const attributes: Attributes = {};
  for (const [key, value] of Object.entries(span.attributes)) {
    if (SPAN_ATTRIBUTE_ALLOW_LIST.has(key)) attributes[key] = value;
  }
  const url = span.attributes[URL_ATTRIBUTE];
  if (typeof url === 'string') attributes['url.template'] = urlTemplate(url);

  const method = attributes[METHOD_ATTRIBUTE];
  const template = attributes['url.template'];
  // Semconv names an HTTP client span "{method} {url.template}" once a template is known.
  const name =
    span.kind === SpanKind.CLIENT && typeof method === 'string' && typeof template === 'string'
      ? `${method} ${template}`
      : span.name;

  return {
    name,
    kind: span.kind,
    spanContext: () => span.spanContext(),
    parentSpanContext: span.parentSpanContext,
    startTime: span.startTime,
    endTime: span.endTime,
    status: { code: span.status.code },
    attributes,
    // Their attributes aren't allow-listed: an event keeps its name and time, a link its context.
    links: span.links.map((link) => ({ context: link.context })),
    events: span.events.map(({ name, time }) => ({ name, time })),
    duration: span.duration,
    ended: span.ended,
    resource: span.resource,
    instrumentationScope: span.instrumentationScope,
    droppedAttributesCount: span.droppedAttributesCount,
    droppedEventsCount: span.droppedEventsCount,
    droppedLinksCount: span.droppedLinksCount,
  };
}

/** Lines of a stack that are frames: V8's "    at …", Firefox's and Safari's "fn@url:line:col". */
const STACK_FRAME = /^\s+at |@.*:\d+:\d+$/;
/** A query string or fragment inside a frame's URL, up to the ":line:col" that ends the frame. */
const FRAME_QUERY = /[?#][^\s()]*?(?=:\d+:\d+\)?$|\)?$)/;
const MAX_FRAMES = 20;
const MAX_FRAME_LENGTH = 300;

/**
 * What an uncaught error is reported with: its type and its stack frames. Not the message, which
 * can quote user input (a JSON parse error repeats the text) — V8 puts it in the stack's first
 * lines, so only frame lines are kept.
 */
export function errorAttributes(error: unknown): Attributes {
  if (!(error instanceof Error)) return { 'exception.type': typeof error };
  const frames = (error.stack ?? '')
    .split('\n')
    .filter((line) => STACK_FRAME.test(line))
    .slice(0, MAX_FRAMES)
    .map((line) => line.replace(FRAME_QUERY, '').slice(0, MAX_FRAME_LENGTH));
  return {
    'exception.type': error.name,
    ...(frames.length > 0 && { 'exception.stacktrace': frames.join('\n') }),
  };
}
