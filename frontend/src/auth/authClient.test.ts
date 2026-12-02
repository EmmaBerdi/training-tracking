import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { refresh } from './authClient';

vi.mock('./tokenStore', () => ({}));

const fetchMock = vi.fn<typeof fetch>();

const session = {
  accessToken: 'access',
  expiresIn: 900,
  email: 'user@example.com',
  displayName: null,
  admin: false,
  userId: 1,
};

/** Runs the callbacks of one lock name one after another, like the browser's LockManager. */
function queueingLocks() {
  let tail: Promise<unknown> = Promise.resolve();
  return {
    request: (_name: string, callback: () => Promise<unknown>) => {
      const run = tail.then(callback);
      tail = run.catch(() => undefined);
      return run;
    },
  };
}

beforeEach(() => {
  vi.stubGlobal('window', {});
  vi.stubGlobal('fetch', fetchMock);
});

afterEach(() => {
  fetchMock.mockReset();
  vi.unstubAllGlobals();
});

describe('refresh', () => {
  it('lets a second refresh start only after the first has its answer', async () => {
    vi.stubGlobal('navigator', { locks: queueingLocks() });
    let answerFirst: (res: Response) => void = () => {};
    fetchMock
      .mockReturnValueOnce(new Promise((resolve) => (answerFirst = resolve)))
      .mockResolvedValueOnce(Response.json(session));

    const first = refresh();
    const second = refresh();
    await vi.waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1));
    await Promise.resolve();
    expect(fetchMock).toHaveBeenCalledTimes(1);

    answerFirst(Response.json(session));
    await expect(first).resolves.toEqual(session);
    await expect(second).resolves.toEqual(session);
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('still refreshes where the browser has no locks', async () => {
    vi.stubGlobal('navigator', {});
    fetchMock.mockResolvedValueOnce(Response.json(session));

    await expect(refresh()).resolves.toEqual(session);
  });
});
