import type {
  BlockKindKey,
  Effort,
  ExerciseType,
  LibraryEntryInput,
  Mode,
  SetKind,
  Side,
  UserStatus,
  View,
} from '../types';
import type { PhaseKind } from '../state/timerOps';

/**
 * How each exercise type is labelled. The keys are the single source of truth for
 * {@link EXERCISE_TYPES} and mirror the CHECK constraint on `exercise.type`.
 */
export const UNIT: Record<ExerciseType, string> = {
  kg: 'kg',
  band: 'Band',
  sek: 'Sek',
  bw: 'Wdh',
  cm: 'cm',
  m: 'm',
  min: 'Min',
  kcal: 'kcal',
  interval: 'Intervall',
};

export const EXERCISE_TYPES = Object.keys(UNIT) as ExerciseType[];

/** The types a library entry can have: an interval exercise's timer belongs to one account. */
export const LIBRARY_TYPES = EXERCISE_TYPES.filter(
  (t): t is LibraryEntryInput['type'] => t !== 'interval',
);

/**
 * Types whose value is a load, so the reps done with it are logged next to it. For `bw` the value
 * already is the rep count; the remaining types measure something reps don't apply to.
 */
export const WITH_REPS: Partial<Record<ExerciseType, true>> = { kg: true, band: true };

/** Named set kinds, so no code compares against a bare `'warmup'`. */
export const SET_KIND = {
  work: 'work',
  warmup: 'warmup',
} as const satisfies Record<SetKind, SetKind>;

/**
 * Types whose working sets may follow warm-up sets: a load to ramp up to, or a rep count to build
 * towards. Times, distances and intervals have nothing to ramp.
 */
export const WITH_WARMUP: Partial<Record<ExerciseType, true>> = { kg: true, band: true, bw: true };

/** Warm-up sets one exercise can plan; mirrors the CHECK on `exercise.warmup_sets`. */
export const MAX_WARMUP_SETS = 10;

/** The longest rest after a round of a group; mirrors the CHECK on `exercise_group.rest_sec`. */
export const MAX_GROUP_REST_SEC = 600;

/** The longest rest after a set of an exercise; mirrors the CHECK on `exercise.rest_sec`. */
export const MAX_EXERCISE_REST_SEC = 600;

/** The rep counts a set accepts; mirrors the CHECK on `session_value.reps`. */
export const REPS_MIN = 1;
export const REPS_MAX = 999;

/**
 * The longest text each field saves; mirrors the backend's `@Size` limits. The plan and logs are
 * saved whole, so one of their fields over its limit would get every later save refused.
 */
export const MAX_LEN = {
  /** A plan's tab label. */
  dayShort: 32,
  /** A plan's title, a block's name and an exercise's name. */
  name: 255,
  reps: 64,
  note: 2000,
  desc: 20000,
  warmup: 500,
  /** A progression step's name, its hint and its target value. */
  stepName: 32,
  stepText: 500,
  stepTarget: 64,
  /** A logged set's value; mirrors `StateService.MAX_VALUE_LENGTH`. */
  value: 64,
  sessionTypeLabel: 64,
  sessionTypeIcon: 32,
  blockKindLabel: 64,
  /** A planned session's or series' note; mirrors `CreatePlannedSessionRequest.MAX_NOTES`. */
  sessionNotes: 2000,
  /** An account's address or display name. */
  account: 255,
} as const;

/** How a side is named in text; empty for a bilateral exercise, which has none. */
export const SIDE_LABEL: Record<Side, string> = { B: '', L: 'Links', R: 'Rechts' };

/** Types whose values are picked from a fixed word list instead of typed as a number. */
export const TEXTY: Partial<Record<ExerciseType, true>> = { band: true };

/** Suggested values offered as one-tap chips when logging a set. */
export const QUICK: Record<ExerciseType, (number | string)[]> = {
  kg: [2.5, 5, 7.5, 10, 12.5, 15, 20, 25, 30, 40],
  sek: [10, 15, 20, 30, 40, 45, 60],
  bw: [3, 5, 6, 8, 10, 12, 15, 20],
  cm: [20, 25, 30, 35, 40, 45, 50],
  m: [1.2, 1.4, 1.6, 1.8, 2.0],
  min: [15, 20, 25, 30],
  kcal: [10, 15, 20, 25, 30, 40, 50],
  band: ['gelb', 'rot', 'grün', 'blau', 'schwarz'],
  // An interval exercise logs no values, only how hard it felt.
  interval: [],
};

/**
 * Types whose sets are summed into a per-workout total, and that total's label. For `bw` the sets
 * are rep counts; for `kcal` each set is one interval round.
 */
export const TOTALLED: Partial<Record<ExerciseType, string>> = {
  bw: 'Wdh gesamt',
  kcal: 'kcal gesamt',
};

/** Effort ratings in rising order; mirrors the CHECK on `session_rating.effort`. */
export const EFFORT_LABEL: Record<Effort, string> = {
  leicht: 'leicht',
  mittel: 'mittel',
  schwer: 'schwer',
};

export const EFFORTS = Object.keys(EFFORT_LABEL) as Effort[];

/** Progression steps one exercise can carry; mirrors `ExerciseDto.MAX_STEPS` on the backend. */
export const MAX_STEPS = 20;

/**
 * The shared kinds' labels, for what names them by key — the library, plan import — and for a block
 * shown before the kinds have loaded. They can't be renamed, so these stay the server's.
 */
export const BLOCK_KIND_LABEL: Record<BlockKindKey, string> = {
  huefte: 'Hüfte',
  skill: 'Skill',
  kraft: 'Kraft',
  explosiv: 'Explosiv',
  core: 'Core',
  ausdauer: 'Ausdauer',
};

/** Colours offered for an own kind: the shared kinds' and a few more; any other can be picked. */
export const BLOCK_KIND_COLORS = [
  '#f2c14e',
  '#5b9bc9',
  '#c6493e',
  '#4e9e6a',
  '#c08040',
  '#a974c9',
  '#4fb3b0',
  '#d46a92',
  '#8a8a94',
];

/** A button in the bottom bar: the two training modes, then the other views. */
export type NavTarget = Mode | Exclude<View, 'training'>;

/** The bottom bar's buttons, in bar order; the introduction names them the same way. */
export const NAV: Record<NavTarget, { icon: string; label: string }> = {
  log: { icon: '◉', label: 'Protokoll' },
  edit: { icon: '◎', label: 'Plan' },
  calendar: { icon: '▦', label: 'Kalender' },
  stats: { icon: '▥', label: 'Statistik' },
};

/** The longest phase a timer accepts, in seconds; mirrors the CHECKs on `interval_timer`. */
export const TIMER_MAX_SEC = 3600;

/** Intervals one timer's round can hold; mirrors `IntervalTimerRequest.MAX_STEPS` on the backend. */
export const TIMER_MAX_STEPS = 20;

/** What the run screen calls each phase of a timer. */
export const PHASE_LABEL: Record<PhaseKind, string> = {
  prepare: 'Vorbereiten',
  work: 'Arbeit',
  rest: 'Pause',
};

/** Photos one exercise can carry; mirrors `ExerciseDto.MAX_IMAGES` on the backend. */
export const MAX_IMAGES = 10;

/** Own library entries one account can keep; mirrors `LibraryExerciseService.MAX_ENTRIES_PER_USER`. */
export const MAX_LIBRARY_ENTRIES = 500;

/** Named account states, so no code compares against a bare `'invited'`. */
export const USER_STATUS = {
  invited: 'invited',
  active: 'active',
  deactivated: 'deactivated',
  deletionPending: 'deletion_pending',
} as const satisfies Record<string, UserStatus>;

export const BLOCK_KINDS = Object.keys(BLOCK_KIND_LABEL) as BlockKindKey[];
