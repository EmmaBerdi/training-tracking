export const SYNC_STATUS = {
  synced: 'synced',
  saving: 'saving',
  /** Edits the server doesn't have yet; they are kept on the device until a save gets through. */
  pending: 'pending',
} as const;

export type SyncStatus = (typeof SYNC_STATUS)[keyof typeof SYNC_STATUS];

/** What survives a reload: the state the server last confirmed, and the edits it hasn't seen. */
export interface SyncSnapshot<T> {
  base: T;
  revision: number;
  local: T | null;
}

/** A save is never based on this, so the first save after a failed load fetches and merges. */
export const UNKNOWN_REVISION = -1;

/** Why a save or a fetch didn't get through, sorted by what the sync does next. */
export const SYNC_FAILURE = {
  /** The save's revision isn't the server's — someone saved since: fetch and merge. */
  conflict: 'conflict',
  /** Goes away by itself — no signal, the server down: keep the edits and try again later. */
  transient: 'transient',
  /** Trying again won't help: report it, and wait for the next edit. */
  refused: 'refused',
} as const;

export type SyncFailure = (typeof SYNC_FAILURE)[keyof typeof SYNC_FAILURE];

export type SyncResult<R> = { ok: true; data: R } | { ok: false; failure: SyncFailure };

/** Someone saving on another device in a loop must not keep this one merging forever. */
const MAX_MERGES = 3;

export interface StateSyncDeps<T> {
  push: (value: T, revision: number) => Promise<SyncResult<{ revision: number }>>;
  pull: () => Promise<SyncResult<{ state: T; revision: number }>>;
  /** Applies the edits made between `base` and `local` to `remote`. */
  merge: (base: T, local: T, remote: T) => T;
  /** Fire and forget; called whenever the snapshot changed. */
  store: (snapshot: SyncSnapshot<T>) => void;
  /** The state now shown has to become `value`: the server's, with the local edits on top. */
  onMerged: (value: T) => void;
  onStatus: (status: SyncStatus) => void;
  /** A save the server refused for a reason that trying again won't fix. */
  onFail: () => void;
}

export interface StateSync<T> {
  edit: (value: T) => void;
  /** Tries the pending edits again, unless the last refusal was one that retrying won't fix. */
  retry: () => void;
  /**
   * Sends what is pending and resolves once no save is running: `true` when the server has every
   * edit, `false` when some are still only on the device.
   */
  settled: () => Promise<boolean>;
  /** Stops writing to the device, so nothing is stored after its data was forgotten. */
  dispose: () => void;
}

/**
 * Runs one save at a time, each sending the newest state; edits that arrive meanwhile only replace
 * it. A save that can't get through keeps the edits on the device until `retry`. One that is
 * based on an old revision fetches the server's state and merges the local edits into it.
 */
export function createStateSync<T>(deps: StateSyncDeps<T>, initial: SyncSnapshot<T>): StateSync<T> {
  let { base, revision, local } = initial;
  let running = false;
  let disposed = false;
  let stuck = false;
  let waiting: ((synced: boolean) => void)[] = [];

  const store = () => {
    if (!disposed) deps.store({ base, revision, local });
  };

  async function drain() {
    if (running || local === null) return;
    running = true;
    stuck = false;
    deps.onStatus(SYNC_STATUS.saving);
    let merges = 0;
    while (local !== null) {
      const sending: T = local;
      const pushed = await settle(deps.push(sending, revision));
      if (pushed.ok) {
        base = sending;
        revision = pushed.data.revision;
        if (local === sending) local = null;
        store();
        continue;
      }
      if (pushed.failure === SYNC_FAILURE.conflict && merges < MAX_MERGES) {
        merges++;
        const pulled = await settle(deps.pull());
        if (!pulled.ok) break;
        // Read after the await: edits made while fetching belong in the merge too.
        local = deps.merge(base, local, pulled.data.state);
        base = pulled.data.state;
        revision = pulled.data.revision;
        store();
        deps.onMerged(local);
        continue;
      }
      if (pushed.failure !== SYNC_FAILURE.transient) {
        stuck = true;
        deps.onFail();
      }
      break;
    }
    running = false;
    deps.onStatus(local === null ? SYNC_STATUS.synced : SYNC_STATUS.pending);
    const done = waiting;
    waiting = [];
    done.forEach((resolve) => resolve(local === null));
  }

  store();
  if (local !== null) void drain();
  else deps.onStatus(SYNC_STATUS.synced);

  return {
    edit(value) {
      local = value;
      store();
      void drain();
    },
    retry() {
      if (!stuck) void drain();
    },
    settled() {
      if (!stuck) void drain();
      if (!running) return Promise.resolve(local === null);
      return new Promise((resolve) => waiting.push(resolve));
    },
    dispose() {
      disposed = true;
    },
  };
}

/** A throw counts as no answer, so it can't leave the sync stuck in `running`. */
function settle<R>(promise: Promise<SyncResult<R>>): Promise<SyncResult<R>> {
  return promise.catch((err: unknown) => {
    console.error(err);
    return { ok: false, failure: SYNC_FAILURE.transient };
  });
}
