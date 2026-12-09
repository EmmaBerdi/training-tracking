import type { Day, Exercise, Plan, Rating, SetKind, Side, WorkoutLog } from '../types';
import { SET_KIND } from '../data/constants';
import { dayExercises } from './planOps';
import { getReps, hasValues } from './logOps';

const SIDES: Side[] = ['B', 'L', 'R'];

/** One entered set; `index` counts from 0 within its side and kind, `reps` is '' when none. */
export interface HistorySet {
  index: number;
  value: string;
  reps: string;
}

/** The sets entered on one side, warm-up or working. */
export interface HistoryLine {
  side: Side;
  kind: SetKind;
  sets: HistorySet[];
}

export interface HistoryExercise {
  exercise: Exercise;
  lines: HistoryLine[];
  rating?: Rating;
}

/** One logged workout as the history lists it; `day` is unset once its plan is deleted. */
export interface HistoryEntry {
  date: string;
  dayId: string;
  day?: Day;
  exercises: HistoryExercise[];
}

/** Per side, the warm-up sets ahead of the working ones, as they were done. */
function lines(log: WorkoutLog, exId: string): HistoryLine[] {
  const found: HistoryLine[] = [];
  for (const side of SIDES) {
    for (const kind of [SET_KIND.warmup, SET_KIND.work]) {
      const values = (kind === SET_KIND.work ? log.vals : log.warmupVals)?.[exId]?.[side] ?? [];
      const sets = values.flatMap((value, index) =>
        value === '' ? [] : [{ index, value, reps: getReps(log, exId, side, index, kind) }],
      );
      if (sets.length) found.push({ side, kind, sets });
    }
  }
  return found;
}

/** Something was entered for the workout: a set, or how an exercise felt. */
export function isLogged(log: WorkoutLog): boolean {
  return hasValues(log) || Object.keys(log.ratings ?? {}).length > 0;
}

/**
 * Every workout something was entered for, newest first, with its exercises in plan order. Only
 * exercises still in the plan can be named: the server keeps no values for a deleted one, so a
 * workout whose plan is gone lists none.
 */
export function historyEntries(plan: Plan, logs: WorkoutLog[]): HistoryEntry[] {
  return logs
    .filter(isLogged)
    .map((log) => {
      const day = plan.days.find((d) => d.id === log.dayId);
      const exercises = (day ? dayExercises(day) : [])
        .map((exercise) => ({
          exercise,
          lines: lines(log, exercise.id),
          rating: log.ratings?.[exercise.id],
        }))
        .filter((x) => x.lines.length > 0 || x.rating);
      return { date: log.date, dayId: log.dayId, day, exercises };
    })
    .sort((a, b) => b.date.localeCompare(a.date));
}
