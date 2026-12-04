import type {
  Exercise,
  ProgressionStep,
  Rating,
  SessionValues,
  SetKind,
  Side,
  WorkoutLog,
} from '../types';
import { MAX_LEN, REPS_MAX, REPS_MIN, SET_KIND } from '../data/constants';
import { exerciseTracks, planRepsHint } from './planOps';

/** Where each kind of set is kept in a log: its values, and the reps done with them. */
const FIELDS = {
  work: { vals: 'vals', reps: 'reps' },
  warmup: { vals: 'warmupVals', reps: 'warmupReps' },
} as const satisfies Record<SetKind, { vals: keyof WorkoutLog; reps: keyof WorkoutLog }>;

type Logged = Record<string, SessionValues> | undefined;

export function findLog(logs: WorkoutLog[], date: string, dayId: string): WorkoutLog | undefined {
  return logs.find((s) => s.date === date && s.dayId === dayId);
}

/**
 * True once any set has been entered, a warm-up set included; a log holding only checked warm-up
 * items does not count.
 */
export function hasValues(log: WorkoutLog | undefined): boolean {
  return [log?.vals, log?.warmupVals].some((logged) =>
    Object.values(logged ?? {}).some((sides) =>
      Object.values(sides).some((values) => values?.some((v) => v !== '')),
    ),
  );
}

/**
 * Whether entering `value` into `log` is the first real entry of that workout: the moment its
 * planned session counts as done. Later entries never re-trigger it, so a session the user set back
 * to "geplant" by hand stays that way.
 */
export function startsWorkout(log: WorkoutLog | undefined, value: string): boolean {
  return value !== '' && !hasValues(log);
}

/**
 * Whether entering `value` into working set `i` finishes that round of a group with another round
 * still to come: the moment its rest starts. A round is done once every member has set `i` on each
 * side it trains, in whatever order they were entered. Changing a set already entered never
 * restarts the rest. An exercise on its own is a group of one, whose round is one set per side.
 */
export function finishesRound(
  log: WorkoutLog | undefined,
  members: Exercise[],
  exId: string,
  side: Side,
  i: number,
  value: string,
): boolean {
  if (value === '' || getVal(log, exId, side, i) !== '') return false;
  const tracks = members.flatMap((x) => exerciseTracks(x).map((t) => ({ ...t, exId: x.id })));
  if (!tracks.some((t) => t.count > i + 1)) return false;
  return tracks.every(
    (t) =>
      t.count <= i || (t.exId === exId && t.side === side) || getVal(log, t.exId, t.side, i) !== '',
  );
}

export function getVal(
  log: WorkoutLog | undefined,
  exId: string,
  side: Side,
  i: number,
  kind: SetKind = SET_KIND.work,
): string {
  const logged: Logged = log?.[FIELDS[kind].vals];
  return logged?.[exId]?.[side]?.[i] ?? '';
}

export function getReps(
  log: WorkoutLog | undefined,
  exId: string,
  side: Side,
  i: number,
  kind: SetKind = SET_KIND.work,
): string {
  const logged: Logged = log?.[FIELDS[kind].reps];
  return logged?.[exId]?.[side]?.[i] ?? '';
}

/** A set as entered: its value, and the reps done with it ('' when none were logged). */
export interface SetEntry {
  value: string;
  reps: string;
}

/**
 * The most recent entry for one position before `beforeDate`, across every logged workout. The reps
 * come from the same workout as the value, so the pair always describes one real set.
 *
 * Built once per render as a lookup rather than scanned per set: the exercise view asks for this
 * on every chip, and the log grows without bound.
 */
export function lastSets(logs: WorkoutLog[], beforeDate: string): Map<string, SetEntry> {
  const byPosition = new Map<string, SetEntry>();
  const earlier = logs
    .filter((s) => s.date < beforeDate)
    .sort((a, b) => a.date.localeCompare(b.date));

  // Ascending, so a later workout overwrites an earlier one for the same position.
  for (const log of earlier) {
    for (const kind of [SET_KIND.work, SET_KIND.warmup]) {
      const logged: Logged = log[FIELDS[kind].vals];
      for (const [exId, sides] of Object.entries(logged ?? {})) {
        for (const [side, values] of Object.entries(sides)) {
          values?.forEach((value, i) => {
            if (value === '') return;
            const reps = getReps(log, exId, side as Side, i, kind);
            byPosition.set(positionKey(exId, side as Side, i, kind), { value, reps });
          });
        }
      }
    }
  }
  return byPosition;
}

/** Warm-up sets number apart from working sets, so their positions get a key of their own. */
export function positionKey(
  exId: string,
  side: Side,
  i: number,
  kind: SetKind = SET_KIND.work,
): string {
  return kind === SET_KIND.warmup ? `${exId}:${side}:w${i}` : `${exId}:${side}:${i}`;
}

export interface EntrySources {
  /** What this workout already holds for the set. */
  current: SetEntry;
  /** The same set the last time it was logged. */
  last: SetEntry;
  /** The set before it in this workout; empty for the first. */
  previous: SetEntry;
  /** The progression step the exercise is at. */
  step: ProgressionStep | undefined;
  /** The rep text in force: the step's, else the plan's. */
  planReps: string;
}

/**
 * What the entry sheet starts with, so a set done like the plan or like last time is one tap. An
 * entered set shows itself. Otherwise the step's targets come first, as moving up a step is meant to
 * change them; then last time, then the set just done, for a set with no history of its own.
 */
export function entryDefaults({ current, last, previous, step, planReps }: EntrySources): SetEntry {
  if (current.value) return current;
  const value = step?.target || last.value || previous.value;
  const logged = last.reps || previous.reps;
  const hint = planRepsHint(planReps);
  if (hint?.kind === 'single' && (step?.reps || !logged)) return { value, reps: String(hint.reps) };
  // A range leaves the choice to its chips, unless a logged count already falls within it.
  if (hint?.kind === 'range' && step?.reps) {
    const inRange = [last.reps, previous.reps].find((r) => hint.reps.includes(Number(r)));
    return { value, reps: inRange ?? '' };
  }
  return { value, reps: logged };
}

/**
 * Why the save would refuse a set as entered, or null when it fits. A number input's own min and max
 * only apply to a submitted form, so the entry sheet asks this instead.
 */
export function entryProblem({ value, reps }: SetEntry): string | null {
  if (value.length > MAX_LEN.value) return `Höchstens ${MAX_LEN.value} Zeichen.`;
  if (reps === '') return null;
  const n = Number(reps);
  if (!/^\d+$/.test(reps) || n < REPS_MIN || n > REPS_MAX) {
    return `Wiederholungen: ganze Zahl von ${REPS_MIN} bis ${REPS_MAX}.`;
  }
  return null;
}

export function setVal(
  logs: WorkoutLog[],
  date: string,
  dayId: string,
  exId: string,
  side: Side,
  i: number,
  value: string,
  reps = '',
  kind: SetKind = SET_KIND.work,
): WorkoutLog[] {
  const fields = FIELDS[kind];
  return upsert(logs, date, dayId, (log) => {
    const vals: Logged = log[fields.vals];
    const sideVals = [...(vals?.[exId]?.[side] ?? [])];
    sideVals[i] = value;
    const next = {
      ...log,
      [fields.vals]: { ...vals, [exId]: { ...vals?.[exId], [side]: sideVals } },
    };
    // Reps never outlive their value; and a log that never had any stays without the field.
    const setReps = value === '' ? '' : reps;
    const logged: Logged = log[fields.reps];
    if (setReps === '' && !logged?.[exId]?.[side]) return next;
    const sideReps = [...(logged?.[exId]?.[side] ?? [])];
    sideReps[i] = setReps;
    return {
      ...next,
      [fields.reps]: { ...logged, [exId]: { ...logged?.[exId], [side]: sideReps } },
    };
  });
}

export function getRating(log: WorkoutLog | undefined, exId: string): Rating | undefined {
  return log?.ratings?.[exId];
}

/** Sets or, with null, removes one exercise's rating; the field stays as {} once it existed. */
export function setRating(
  logs: WorkoutLog[],
  date: string,
  dayId: string,
  exId: string,
  rating: Rating | null,
): WorkoutLog[] {
  return upsert(logs, date, dayId, (log) => {
    const ratings = { ...log.ratings };
    if (rating) ratings[exId] = rating;
    else delete ratings[exId];
    return { ...log, ratings };
  });
}

export function toggleWarmup(
  logs: WorkoutLog[],
  date: string,
  dayId: string,
  index: number,
): WorkoutLog[] {
  return upsert(logs, date, dayId, (log) => {
    const warm = [...log.warm];
    warm[index] = !warm[index];
    return { ...log, warm };
  });
}

/** Applies `updater` to the log for this day, starting an empty one if none exists yet. */
function upsert(
  logs: WorkoutLog[],
  date: string,
  dayId: string,
  updater: (log: WorkoutLog) => WorkoutLog,
): WorkoutLog[] {
  const existing = findLog(logs, date, dayId);
  const next = updater(existing ?? { date, dayId, vals: {}, warm: [] });
  return existing ? logs.map((s) => (s === existing ? next : s)) : [...logs, next];
}
