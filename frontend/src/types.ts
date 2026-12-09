export type ExerciseType = 'kg' | 'band' | 'sek' | 'bw' | 'cm' | 'm' | 'min' | 'kcal' | 'interval';

/** The six shared kinds; mirrors the CHECK on `block_kind.kind_key`. */
export type BlockKindKey = 'huefte' | 'skill' | 'kraft' | 'explosiv' | 'core' | 'ausdauer';

/** One of the six shared kinds, or one of the account's own, which it may rename, recolour and delete. */
export interface BlockKind {
  id: string;
  /** Only on the shared kinds. */
  key?: BlockKindKey;
  label: string;
  /** `#rrggbb`. */
  color: string;
  custom: boolean;
}

/** What creating an own kind, or renaming and recolouring one, sends. */
export interface BlockKindInput {
  label: string;
  color: string;
}

export type Side = 'B' | 'L' | 'R';

/** How hard an exercise felt in one workout. */
export type Effort = 'leicht' | 'mittel' | 'schwer';

/** One step of a planned progression ("W2 3×5"); `sets` and `reps` replace the plan's when set. */
export interface ProgressionStep {
  name: string;
  sets?: number;
  reps?: string;
  text?: string;
  /** The target per set in the exercise's unit; without it, entries start from what was logged. */
  target?: string;
}

interface ExerciseBase {
  id: string;
  name: string;
  type: ExerciseType;
  reps: string;
  note?: string;
  desc?: string;
  /**
   * The setup photos in display order, held as the ids the uploads answered with rather than as
   * bytes: every plan edit re-sends the whole plan, and the pictures live on the backend.
   */
  imageIds?: string[];
  /** The planned progression in order; sent as [] once edited, so the backend can tell it apart. */
  steps?: ProgressionStep[];
  /** Index into `steps` of the step the exercise is at; 0 when unset. */
  step?: number;
  /** The interval timer an `interval` exercise runs, by its backend id. */
  timerId?: string;
  /** Warm-up sets before the working sets, per side; sent as 0 once edited, like `steps` as []. */
  warmupSets?: number;
  /**
   * The rest after each set, in seconds; unset or 0 runs no rest timer. Sent as 0 once edited, like
   * `warmupSets`. A grouped exercise rests by its group's `restSec` instead.
   */
  restSec?: number;
  /** The {@link ExerciseGroup} of its block this exercise is done in turns with. */
  groupId?: string;
}

export interface BilateralExercise extends ExerciseBase {
  uni: false;
  sets: number;
}

export interface UnilateralExercise extends ExerciseBase {
  uni: true;
  setsL: number;
  setsR: number;
}

export type Exercise = BilateralExercise | UnilateralExercise;

/** What a library entry holds of an exercise, and what saving one sends. */
export interface LibraryEntryInput {
  name: string;
  /** Never `interval`: a timer belongs to one account, so the library can't hand one out. */
  type: Exclude<ExerciseType, 'interval'>;
  uni: boolean;
  /** One of the shared kinds: an entry everyone may see can't point at one account's own. */
  blockKind?: BlockKindKey;
  sets?: number;
  reps?: string;
  description?: string;
  /** Seen by every account, not only its owner. Never says whose it is. */
  shared: boolean;
  /**
   * The setup photos in display order, where the user can see them: their own uploads on an own
   * entry, library photos on a built-in one. Another user's are copied to the user when they pick
   * it, and can't be read before.
   */
  imageIds?: string[];
}

/**
 * An entry of the exercise library. Picking one copies it into the plan as an ordinary exercise, so
 * the plan never refers back to it. Sets and reps are often unset; the plan's defaults apply then.
 */
export interface LibraryExercise extends LibraryEntryInput {
  id: string;
  /** The caller's own entry, which they may edit. */
  own: boolean;
  /** From the dataset, for everyone; an admin may change its photos and nothing else. */
  builtIn: boolean;
  /** The caller may delete it: their own, or, for an admin, one someone else shared. */
  removable: boolean;
  /** How many setup photos picking it brings along. */
  imageCount: number;
}

/**
 * A superset (two exercises) or circuit (more), done in turns: one set of each, round after round.
 * Its members sit next to each other in the block and share one set count.
 */
export interface ExerciseGroup {
  id: string;
  /** The pause after each round; unset runs no rest timer. */
  restSec?: number;
}

/**
 * A block names its kind by `kindId`. `kind` is the shared kind's key, which the server still sends
 * alongside and takes on its own — from a plan import, a new block, or an older copy on the device.
 * A block of an own kind has no key.
 */
export interface Block {
  kindId?: string;
  kind?: BlockKindKey;
  name: string;
  ex: Exercise[];
  /** Sent as [] once edited, like `steps`, so the backend can tell a removed group apart. */
  groups?: ExerciseGroup[];
}

export interface Day {
  id: string;
  short: string;
  /** The activity this plan is a workout for; scheduling offers a type's plans under that type. */
  sessionTypeId: string;
  title: string;
  blocks: Block[];
}

export interface Plan {
  warmup: string[];
  days: Day[];
}

/** Values logged for one exercise, keyed by side; each array is indexed by set number. */
export type SessionValues = Partial<Record<Side, string[]>>;

/** Whether a logged set counts or only led up to the ones that do; mirrors `session_value.kind`. */
export type SetKind = 'work' | 'warmup';

/** One logged workout: what was entered on `date` against the plan `dayId`. */
export interface WorkoutLog {
  date: string;
  dayId: string;
  vals: Record<string, SessionValues>;
  /** Reps done per set, shaped like `vals`; '' or missing where none were logged. */
  reps?: Record<string, SessionValues>;
  /** How hard each exercise felt, by exercise id; kept as {} once rated, like `steps`. */
  ratings?: Record<string, Rating>;
  warm: boolean[];
  /**
   * Warm-up sets, shaped like `vals` but numbered apart from the working sets, so stats and "last
   * time" never mix the two. Kept as {} once logged, so the backend can tell a cleared one apart.
   */
  warmupVals?: Record<string, SessionValues>;
  /** Reps per warm-up set, shaped like `warmupVals`. */
  warmupReps?: Record<string, SessionValues>;
}

/** An effort rating with the progression step it was given at. */
export interface Rating {
  effort: Effort;
  step?: string;
}

/** One interval of a timer's round: work, then rest. */
export interface TimerStep {
  workSec: number;
  restSec: number;
  /** The exercise done during the work ("High Knees"); null or absent when unnamed. */
  name?: string | null;
}

/**
 * One round of an interval exercise: prepare once, then its intervals in order. The exercise sets
 * how many rounds.
 */
export interface IntervalTimer {
  id: string;
  name: string;
  prepareSec: number;
  steps: TimerStep[];
}

/** Everything needed to create or replace a timer; the id is assigned by the backend. */
export type IntervalTimerInput = Omit<IntervalTimer, 'id'>;

export interface AppState {
  plan: Plan;
  logs: WorkoutLog[];
}

/** Identifies one block within the plan: the block at `index` on `dayId`. */
export interface BlockRef {
  dayId: string;
  index: number;
}

export type Mode = 'log' | 'edit';

/** Which surface fills the screen; training is further split by {@link Mode}. */
export type View = 'training' | 'calendar' | 'stats';

export type PlannedSessionStatus = 'planned' | 'done' | 'skipped';

/** The account states the backend stores (`user.status`), mirrored from its CHECK constraint. */
export type UserStatus = 'invited' | 'active' | 'deactivated' | 'deletion_pending';

export interface SessionType {
  id: string;
  label: string;
  color?: string;
  icon?: string;
  /** True = user-created and deletable; false = seeded default, shared by every account. */
  custom: boolean;
}

export interface PlannedSession {
  id: string;
  date: string; // YYYY-MM-DD
  time?: string; // HH:mm
  sessionTypeId: string;
  dayId?: string; // optional link to a structured plan Day, chosen when scheduling
  status: PlannedSessionStatus;
  notes?: string;
  /** Set when this session is one occurrence of a series; drives the "nur dieser Termin?" prompt. */
  ruleId?: string;
  /** True when that series rotates its plans, so skipping asks what happens to the missed plan. */
  rotating?: boolean;
}

/** Weekday bits in a weekly rule's mask: Mo=1, Di=2, Mi=4, Do=8, Fr=16, Sa=32, So=64. */
export type WeekdayMask = number;

export type RecurrencePattern = 'weekly' | 'interval';

/**
 * Which workout each date of a series gets. The pattern says *when* the series trains, this says
 * *what*: the same plan every time, one plan per weekday, or the next plan of a rotation.
 */
export type PlanMode = 'fixed' | 'weekday' | 'rotation';

/** One plan slot: `position` is the weekday index (Mo=0) for 'weekday', the cycle step for 'rotation'. */
export interface RulePlan {
  position: number;
  dayId: string;
}

export interface RecurringRule {
  id: string;
  sessionTypeId: string;
  /** The pinned plan; only used by planMode 'fixed'. */
  dayId?: string;
  time?: string;
  notes?: string;
  pattern: RecurrencePattern;
  weekdays?: WeekdayMask;
  intervalDays?: number;
  /** 'weekly' only: its weekdays come round every this many weeks; absent means every week. */
  intervalWeeks?: number;
  startDate: string;
  endDate?: string;
  planMode: PlanMode;
  /** Empty for 'fixed'; keyed by weekday for 'weekday'; in cycle order for 'rotation'. */
  plans: RulePlan[];
}

/** Everything needed to create a recurring rule; the id is assigned by the backend. */
export type NewRecurringRule = Omit<RecurringRule, 'id'>;

/** Redefining a series: `from` is the first date the new definition applies to (default today). */
export type RuleUpdate = Omit<NewRecurringRule, 'startDate'> & { from?: string };

/** Which occurrences an edit to a series applies to. */
export type EditScope = 'one' | 'future';

/**
 * What skipping or deleting one occurrence of a rotation does to the plans after it: `hold` lets
 * the missed slot burn its cycle step, `shift` carries the missed plan over to the next date.
 */
export type Rotation = 'hold' | 'shift';
