import { describe, expect, it } from 'vitest';
import { SpanKind, SpanStatusCode, type Attributes } from '@opentelemetry/api';
import type { ReadableSpan } from '@opentelemetry/sdk-trace';
import { errorAttributes, scrubSpan, urlTemplate } from './scrub';

const UUID = '3f2b8c1e-9d4a-4e6b-8f1a-2c3d4e5f6a7b';

describe('urlTemplate', () => {
  it.each([
    [`https://app.example/api/planned-sessions/${UUID}`, '/api/planned-sessions/{id}'],
    [
      `https://app.example/api/planned-sessions/${UUID}/status`,
      '/api/planned-sessions/{id}/status',
    ],
    [`https://app.example/api/admin/library/${UUID}/images`, '/api/admin/library/{id}/images'],
    ['https://app.example/api/exercise-images/42', '/api/exercise-images/{id}'],
    ['https://app.example/api/calendar/AbC_dEf-123.ics', '/api/calendar/{token}.ics'],
    ['https://app.example/api/calendar/lowercaseonly.ics', '/api/calendar/{token}.ics'],
    ['https://app.example/api/state', '/api/state'],
    ['https://app.example/api/auth/password-reset/request', '/api/auth/password-reset/request'],
    ['https://app.example/whats-new.json', '/whats-new.json'],
    ['https://app.example/', '/'],
    ['/api/state', '/api/state'],
  ])('templates %s as %s', (url, template) => {
    expect(urlTemplate(url)).toBe(template);
  });

  it('drops the query string and the fragment', () => {
    expect(urlTemplate('https://app.example/api/planned-sessions?from=2026-01-01&to=x@y.z')).toBe(
      '/api/planned-sessions',
    );
    expect(urlTemplate('https://app.example/#invite=secret-token')).toBe('/');
  });

  it('templates segments that are not plain words, wherever they are', () => {
    expect(urlTemplate('https://app.example/assets/index-DR-JWgGv.js')).toBe('/assets/{id}');
    expect(urlTemplate('https://app.example/api/library/1a2b')).toBe('/api/library/{id}');
  });
});

function span(overrides: Partial<ReadableSpan> & { attributes: Attributes }): ReadableSpan {
  return {
    name: 'GET',
    kind: SpanKind.CLIENT,
    spanContext: () => ({ traceId: 't', spanId: 's', traceFlags: 1 }),
    startTime: [0, 0],
    endTime: [0, 1],
    status: { code: SpanStatusCode.ERROR, message: 'quoted text' },
    links: [],
    events: [],
    duration: [0, 1],
    ended: true,
    resource: {} as ReadableSpan['resource'],
    instrumentationScope: { name: 'fetch' },
    droppedAttributesCount: 0,
    droppedEventsCount: 0,
    droppedLinksCount: 0,
    ...overrides,
  };
}

describe('scrubSpan', () => {
  it('names a fetch span by its template and keeps no raw URL', () => {
    const scrubbed = scrubSpan(
      span({
        attributes: {
          'http.request.method': 'PUT',
          'url.full': `https://app.example/api/planned-sessions/${UUID}?scope=series`,
          'url.path': `/api/planned-sessions/${UUID}`,
          'http.response.status_code': 200,
          'server.address': 'app.example',
        },
      }),
    );

    expect(scrubbed.name).toBe('PUT /api/planned-sessions/{id}');
    expect(scrubbed.attributes).toEqual({
      'http.request.method': 'PUT',
      'url.template': '/api/planned-sessions/{id}',
      'http.response.status_code': 200,
      'server.address': 'app.example',
    });
    expect(JSON.stringify(scrubbed.attributes)).not.toContain(UUID);
    expect(scrubbed.status).toEqual({ code: SpanStatusCode.ERROR });
    expect(scrubbed.spanContext().traceId).toBe('t');
  });

  it('drops the document URL with its fragment and the user agent from a document load', () => {
    const scrubbed = scrubSpan(
      span({
        name: 'documentLoad',
        kind: SpanKind.INTERNAL,
        attributes: {
          'url.full': 'https://app.example/#invite=secret-token',
          'user_agent.original': 'Mozilla/5.0',
        },
      }),
    );

    expect(scrubbed.name).toBe('documentLoad');
    expect(scrubbed.attributes).toEqual({ 'url.template': '/' });
  });

  it('keeps events and links without their attributes', () => {
    const linked = { traceId: 'l', spanId: 'k', traceFlags: 1 };
    const scrubbed = scrubSpan(
      span({
        attributes: {},
        events: [{ name: 'fetchStart', time: [1, 2], attributes: { 'url.full': UUID } }],
        links: [{ context: linked, attributes: { 'enduser.id': UUID } }],
      }),
    );

    expect(scrubbed.events).toEqual([{ name: 'fetchStart', time: [1, 2] }]);
    expect(scrubbed.links).toEqual([{ context: linked }]);
  });

  it('drops attributes it does not know', () => {
    const scrubbed = scrubSpan(span({ attributes: { 'enduser.id': UUID, 'http.url': 'x' } }));

    expect(scrubbed.attributes).toEqual({});
    expect(scrubbed.name).toBe('GET');
  });
});

describe('errorAttributes', () => {
  it('keeps the type and the frames but not the message', () => {
    const error = new SyntaxError('Unexpected token, "my secret note" is not valid JSON');
    error.stack = [
      'SyntaxError: Unexpected token, "my secret note"',
      'is not valid JSON',
      '    at JSON.parse (<anonymous>)',
      '    at load (https://app.example/assets/index-abc.js?v=1:1:2345)',
      'load@https://app.example/assets/index-abc.js#frag:1:2345',
    ].join('\n');

    expect(errorAttributes(error)).toEqual({
      'exception.type': 'SyntaxError',
      'exception.stacktrace': [
        '    at JSON.parse (<anonymous>)',
        '    at load (https://app.example/assets/index-abc.js:1:2345)',
        'load@https://app.example/assets/index-abc.js:1:2345',
      ].join('\n'),
    });
  });

  it('reports only the type of a rejection that is not an Error', () => {
    expect(errorAttributes('user@example.com')).toEqual({ 'exception.type': 'string' });
    expect(errorAttributes(undefined)).toEqual({ 'exception.type': 'undefined' });
  });

  it('caps the number of frames', () => {
    const error = new Error('x');
    error.stack = [
      'Error: x',
      ...Array.from({ length: 50 }, (_, i) => `    at f${i} (a.js:1:1)`),
    ].join('\n');

    expect(String(errorAttributes(error)['exception.stacktrace']).split('\n')).toHaveLength(20);
  });
});
