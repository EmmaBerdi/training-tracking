import type { AppState, Day, WorkoutLog } from '../types';

/**
 * Puts the edits a device made since `base` on top of `remote`, the newer state another device
 * saved. Each workout and each plan is one unit: the device's version wins where it changed that
 * one, the server's everywhere else. Only when both devices changed the same workout or plan does
 * an edit get lost, and the one at hand wins.
 */
export function mergeOfflineEdits(base: AppState, local: AppState, remote: AppState): AppState {
  return {
    plan: {
      warmup: sameData(local.plan.warmup, base.plan.warmup)
        ? remote.plan.warmup
        : local.plan.warmup,
      days: mergeUnits(base.plan.days, local.plan.days, remote.plan.days, dayKey),
    },
    logs: mergeUnits(base.logs, local.logs, remote.logs, logKey),
  };
}

const dayKey = (d: Day) => d.id;
const logKey = (l: WorkoutLog) => `${l.date}/${l.dayId}`;

/** In the server's order; units the device added go last, ones it removed are dropped. */
function mergeUnits<T>(base: T[], local: T[], remote: T[], key: (unit: T) => string): T[] {
  const baseByKey = new Map(base.map((u) => [key(u), u]));
  const localByKey = new Map(local.map((u) => [key(u), u]));
  const changed = new Set(
    local.filter((u) => !sameData(u, baseByKey.get(key(u)))).map((u) => key(u)),
  );
  const removed = new Set(base.map(key).filter((k) => !localByKey.has(k)));

  const merged = remote
    .filter((u) => !removed.has(key(u)))
    .map((u) => (changed.has(key(u)) ? (localByKey.get(key(u)) as T) : u));
  const onServer = new Set(remote.map(key));
  return [...merged, ...local.filter((u) => changed.has(key(u)) && !onServer.has(key(u)))];
}

/**
 * Structural equality for JSON-shaped data. A key holding `undefined` counts as absent: the server
 * leaves such fields out, while an edit on the device may spell them out.
 */
export function sameData(a: unknown, b: unknown): boolean {
  if (a === b) return true;
  if (typeof a !== 'object' || typeof b !== 'object' || a === null || b === null) return false;
  if (Array.isArray(a) !== Array.isArray(b)) return false;
  const left = a as Record<string, unknown>;
  const right = b as Record<string, unknown>;
  const keys = definedKeys(left);
  return (
    keys.length === definedKeys(right).length && keys.every((k) => sameData(left[k], right[k]))
  );
}

function definedKeys(o: Record<string, unknown>): string[] {
  return Object.keys(o).filter((k) => o[k] !== undefined);
}
