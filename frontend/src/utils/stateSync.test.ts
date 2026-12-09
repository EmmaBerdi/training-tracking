import { describe, expect, it, vi } from 'vitest';
import {
  createStateSync,
  SYNC_FAILURE,
  SYNC_STATUS,
  type StateSyncDeps,
  type SyncFailure,
  type SyncResult,
  type SyncSnapshot,
} from './stateSync';

type Pushed = SyncResult<{ revision: number }>;

/** A sync over strings whose saves stay in flight until the test settles them. */
function setup(initial: SyncSnapshot<string> = { base: '', revision: 0, local: null }) {
  const pushes: {
    value: string;
    revision: number;
    settle: (r: Pushed) => void;
    fail: (e: Error) => void;
  }[] = [];
  const pulls: ((r: SyncResult<{ state: string; revision: number }>) => void)[] = [];
  const deps = {
    push: vi.fn(
      (value: string, revision: number) =>
        new Promise<Pushed>((settle, fail) => pushes.push({ value, revision, settle, fail })),
    ),
    pull: vi.fn(
      () => new Promise<SyncResult<{ state: string; revision: number }>>((r) => pulls.push(r)),
    ),
    merge: vi.fn((base: string, local: string, remote: string) => `${remote}+${local}-${base}`),
    store: vi.fn<StateSyncDeps<string>['store']>(),
    onMerged: vi.fn(),
    onStatus: vi.fn(),
    onFail: vi.fn(),
  } satisfies StateSyncDeps<string>;
  const sync = createStateSync(deps, initial);
  const lastStatus = () => deps.onStatus.mock.lastCall?.[0];
  const lastStored = () => deps.store.mock.lastCall?.[0];
  return { sync, deps, pushes, pulls, lastStatus, lastStored };
}

const saved = (revision: number): Pushed => ({ ok: true, data: { revision } });
const failed = (failure: SyncFailure): Pushed => ({ ok: false, failure });

/** Lets the sync's awaits run after a call was settled. */
const flush = () => new Promise((resolve) => setTimeout(resolve));

describe('createStateSync', () => {
  it('starts saving right away, based on the revision it was given', () => {
    const { sync, pushes } = setup({ base: '', revision: 4, local: null });

    sync.edit('a');

    expect(pushes.map((p) => [p.value, p.revision])).toEqual([['a', 4]]);
  });

  it('never runs two saves at once, and sends only the newest edit after one', async () => {
    const { sync, pushes } = setup();

    sync.edit('a');
    sync.edit('b');
    sync.edit('c');
    expect(pushes).toHaveLength(1);

    pushes[0].settle(saved(1));
    await flush();

    expect(pushes.map((p) => [p.value, p.revision])).toEqual([
      ['a', 0],
      ['c', 1],
    ]);
  });

  it('is synced once everything got through, and remembers that on the device', async () => {
    const { sync, pushes, lastStatus, lastStored } = setup();

    sync.edit('a');
    expect(lastStatus()).toBe(SYNC_STATUS.saving);
    expect(lastStored()).toEqual({ base: '', revision: 0, local: 'a' });

    pushes[0].settle(saved(1));
    await flush();

    expect(lastStatus()).toBe(SYNC_STATUS.synced);
    expect(lastStored()).toEqual({ base: 'a', revision: 1, local: null });
  });

  it('keeps edits that could not be sent, without reporting a failure', async () => {
    const { sync, deps, pushes, lastStatus, lastStored } = setup();

    sync.edit('a');
    pushes[0].settle(failed(SYNC_FAILURE.transient));
    await flush();

    expect(lastStatus()).toBe(SYNC_STATUS.pending);
    expect(lastStored()).toEqual({ base: '', revision: 0, local: 'a' });
    expect(deps.onFail).not.toHaveBeenCalled();
  });

  it('sends the kept edits again on retry', async () => {
    const { sync, pushes, lastStatus } = setup();

    sync.edit('a');
    pushes[0].settle(failed(SYNC_FAILURE.transient));
    await flush();
    sync.retry();
    pushes[1].settle(saved(1));
    await flush();

    expect(pushes[1].value).toBe('a');
    expect(lastStatus()).toBe(SYNC_STATUS.synced);
  });

  it('sends what a reload found unsent as soon as it starts', () => {
    const { pushes } = setup({ base: 'a', revision: 3, local: 'b' });

    expect(pushes.map((p) => [p.value, p.revision])).toEqual([['b', 3]]);
  });

  it('merges into the newer state when the save was based on an old one, then saves that', async () => {
    const { sync, deps, pushes, pulls } = setup({ base: 'a', revision: 1, local: null });

    sync.edit('b');
    pushes[0].settle(failed(SYNC_FAILURE.conflict));
    await flush();
    pulls[0]({ ok: true, data: { state: 'r', revision: 5 } });
    await flush();

    expect(deps.merge).toHaveBeenCalledWith('a', 'b', 'r');
    expect(deps.onMerged).toHaveBeenCalledWith('r+b-a');
    expect(pushes.map((p) => [p.value, p.revision])).toEqual([
      ['b', 1],
      ['r+b-a', 5],
    ]);
  });

  it('includes an edit made while the newer state was being fetched', async () => {
    const { sync, deps, pushes, pulls } = setup({ base: 'a', revision: 1, local: null });

    sync.edit('b');
    pushes[0].settle(failed(SYNC_FAILURE.conflict));
    await flush();
    sync.edit('c');
    pulls[0]({ ok: true, data: { state: 'r', revision: 5 } });
    await flush();

    expect(deps.merge).toHaveBeenCalledWith('a', 'c', 'r');
  });

  it('gives up merging after a few rounds and reports it', async () => {
    const { sync, deps, pushes, pulls, lastStatus } = setup();

    sync.edit('a');
    for (let round = 0; round < 4; round++) {
      pushes[round].settle(failed(SYNC_FAILURE.conflict));
      await flush();
      pulls[round]?.({ ok: true, data: { state: 'r', revision: round + 1 } });
      await flush();
    }

    expect(pushes).toHaveLength(4);
    expect(deps.onFail).toHaveBeenCalledTimes(1);
    expect(lastStatus()).toBe(SYNC_STATUS.pending);
  });

  it('reports a refused save and leaves it for the next edit instead of retrying', async () => {
    const { sync, deps, pushes } = setup();

    sync.edit('a');
    pushes[0].settle(failed(SYNC_FAILURE.refused));
    await flush();
    sync.retry();
    expect(pushes).toHaveLength(1);
    expect(deps.onFail).toHaveBeenCalledTimes(1);

    sync.edit('b');
    expect(pushes[1].value).toBe('b');
  });

  it('treats a throwing save as one that did not get through', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    const { sync, deps, pushes, lastStatus } = setup();

    sync.edit('a');
    pushes[0].fail(new Error('boom'));
    await flush();

    expect(lastStatus()).toBe(SYNC_STATUS.pending);
    expect(deps.onFail).not.toHaveBeenCalled();
  });

  it('is settled right away when nothing is pending', async () => {
    const { sync } = setup();

    await expect(sync.settled()).resolves.toBe(true);
  });

  it('settles once the running save and the edits made meanwhile got through', async () => {
    const { sync, pushes } = setup();
    let synced: boolean | undefined;

    sync.edit('a');
    void sync.settled().then((s) => (synced = s));
    sync.edit('b');
    pushes[0].settle(saved(1));
    await flush();
    expect(synced).toBeUndefined();

    pushes[1].settle(saved(2));
    await flush();
    expect(synced).toBe(true);
  });

  it('sends kept edits again when asked to settle, and says if they still did not get through', async () => {
    const { sync, pushes } = setup();

    sync.edit('a');
    pushes[0].settle(failed(SYNC_FAILURE.transient));
    await flush();
    const settled = sync.settled();
    expect(pushes).toHaveLength(2);

    pushes[1].settle(failed(SYNC_FAILURE.transient));
    await expect(settled).resolves.toBe(false);
  });

  it('does not resend a refused save to settle', async () => {
    const { sync, pushes } = setup();

    sync.edit('a');
    pushes[0].settle(failed(SYNC_FAILURE.refused));
    await flush();

    await expect(sync.settled()).resolves.toBe(false);
    expect(pushes).toHaveLength(1);
  });

  it('stops writing to the device once disposed', async () => {
    const { sync, deps, pushes } = setup();

    sync.edit('a');
    const writes = deps.store.mock.calls.length;
    sync.dispose();
    pushes[0].settle(saved(1));
    await flush();

    expect(deps.store).toHaveBeenCalledTimes(writes);
  });
});
