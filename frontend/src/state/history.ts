import type { Day, Effort, Exercise, Plan, SetKind, Side, WorkoutLog } from '../types';
import { SET_KIND } from '../data/constants';
import { formatSet } from '../utils/format';
import { dayExercises } from './planOps';
import { getReps, hasValues } from './logOps';

const SIDES: Side[] = ['B', 'L', 'R'];

/** The sets entered on one side, warm-up or working, each as "60 × 8". */
export interface HistoryLine {
  side: Side;
  kind: SetKind;
  sets: string[];
}

export interface HistoryExercise {
  exercise: Exercise;
  lines: HistoryLine[];
  effort?: Effort;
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
      const sets = values.flatMap((value, i) =>
        value === '' ? [] : [formatSet(value, getReps(log, exId, side, i, kind))],
      );
      if (sets.length) found.push({ side, kind, sets });
    }
  }
  return found;
}

/**
 * Every workout something was entered for, newest first, with its exercises in plan order. Only
 * exercises still in the plan can be named: the server keeps no values for a deleted one, so a
 * workout whose plan is gone lists none.
 */
export function historyEntries(plan: Plan, logs: WorkoutLog[]): HistoryEntry[] {
  return logs
    .filter((log) => hasValues(log) || Object.keys(log.ratings ?? {}).length > 0)
    .map((log) => {
      const day = plan.days.find((d) => d.id === log.dayId);
      const exercises = (day ? dayExercises(day) : [])
        .map((exercise) => ({
          exercise,
          lines: lines(log, exercise.id),
          effort: log.ratings?.[exercise.id]?.effort,
        }))
        .filter((x) => x.lines.length > 0 || x.effort);
      return { date: log.date, dayId: log.dayId, day, exercises };
    })
    .sort((a, b) => b.date.localeCompare(a.date));
}
