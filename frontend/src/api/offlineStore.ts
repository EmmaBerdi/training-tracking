/**
 * The device's copy of an account's data, so the app opens and logs without a connection. Kept in
 * IndexedDB rather than localStorage: the whole state is written on every edit and can outgrow the
 * few megabytes localStorage allows. Entries are keyed by `[userId, name]`, so another account
 * signed in on the same device never sees them.
 *
 * Every failure (private mode, storage full or blocked) is logged and otherwise ignored: without
 * the copy the app still works online, as it did before there was one.
 */

const DB_NAME = 'training-offline';
const STORE = 'cache';

let opening: Promise<IDBDatabase> | null = null;

function openDb(): Promise<IDBDatabase> {
  opening ??= new Promise<IDBDatabase>((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, 2);
    req.onupgradeneeded = (event) => {
      if (event.oldVersion < 1) {
        req.result.createObjectStore(STORE);
        return;
      }
      // Version 1 keyed entries by the account's numeric id, which no account answers to since
      // external ids. Numbers sort before strings, so this range holds exactly those entries.
      req.transaction?.objectStore(STORE).delete(IDBKeyRange.upperBound([''], true));
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  }).catch((err: unknown) => {
    opening = null;
    throw err;
  });
  return opening;
}

async function run<T>(
  mode: IDBTransactionMode,
  op: (store: IDBObjectStore) => IDBRequest<T>,
): Promise<T | undefined> {
  try {
    const db = await openDb();
    return await new Promise<T>((resolve, reject) => {
      const req = op(db.transaction(STORE, mode).objectStore(STORE));
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    });
  } catch (err) {
    console.error(err);
    return undefined;
  }
}

export async function readCache<T>(userId: string, name: string): Promise<T | undefined> {
  return (await run('readonly', (s) => s.get([userId, name]))) as T | undefined;
}

export async function writeCache(userId: string, name: string, value: unknown): Promise<void> {
  await run('readwrite', (s) => s.put(value, [userId, name]));
}

/**
 * Loads through the device's copy: a fresh answer replaces the copy, and without one the copy is
 * used instead, so what a workout needs is there without signal.
 */
export async function loadKept<T>(
  userId: string,
  name: string,
  load: () => Promise<T | null>,
): Promise<T | null> {
  const data = await load();
  if (data) void writeCache(userId, name, data);
  return data ?? (await readCache<T>(userId, name)) ?? null;
}

/** Every entry of the account. An array sorts after any string, so `[userId, []]` ends the range. */
export async function forgetUser(userId: string): Promise<void> {
  await run('readwrite', (s) => s.delete(IDBKeyRange.bound([userId], [userId, []])));
}
