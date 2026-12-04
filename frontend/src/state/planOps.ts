import type {
  BilateralExercise,
  Block,
  BlockKind,
  BlockRef,
  Day,
  Exercise,
  ExerciseGroup,
  LibraryEntryInput,
  LibraryExercise,
  Plan,
  ProgressionStep,
  SessionType,
  Side,
  UnilateralExercise,
} from '../types';
import { uid } from '../data/plan';
import {
  MAX_EXERCISE_REST_SEC,
  MAX_GROUP_REST_SEC,
  MAX_STEPS,
  MAX_WARMUP_SETS,
  WITH_REPS,
  WITH_WARMUP,
} from '../data/constants';

const NEW_SETS = 3;
const NEW_REPS = '8';

function newExercise(): BilateralExercise {
  return { id: uid(), name: 'Neue Übung', type: 'kg', uni: false, sets: NEW_SETS, reps: NEW_REPS };
}

/**
 * A plan exercise copied from a library entry, with a fresh id so the copy is the plan's own. Sets
 * and reps the entry leaves open start like a new exercise's, except that a type which doesn't
 * count reps (seconds, minutes) gets no rep text rather than an "8" that would mean nothing.
 */
export function exerciseFromLibrary(entry: LibraryExercise, imageIds: string[] = []): Exercise {
  const sets = entry.sets ?? NEW_SETS;
  const countsReps = WITH_REPS[entry.type] || entry.type === 'bw';
  const base = {
    id: uid(),
    name: entry.name,
    type: entry.type,
    reps: entry.reps ?? (countsReps ? NEW_REPS : ''),
    ...(entry.description ? { desc: entry.description } : {}),
    ...(imageIds.length ? { imageIds } : {}),
  };
  return entry.uni
    ? { ...base, uni: true, setsL: sets, setsR: sets }
    : { ...base, uni: false, sets };
}

/**
 * A plan exercise as a new library entry, private until the user shares it. What describes the
 * exercise goes along, setup photos included; note and progression are about this user's training.
 * A left/right exercise keeps its larger side's sets. Null for an interval exercise, whose timer is
 * the user's own.
 */
export function libraryEntryFromExercise(
  x: Exercise,
  blockKind: BlockKind,
): LibraryEntryInput | null {
  if (x.type === 'interval') return null;
  return {
    name: x.name.trim(),
    type: x.type,
    uni: x.uni,
    blockKind,
    sets: x.uni ? Math.max(x.setsL, x.setsR) : x.sets,
    ...(x.reps.trim() ? { reps: x.reps.trim() } : {}),
    ...(x.desc?.trim() ? { description: x.desc } : {}),
    ...(x.imageIds?.length ? { imageIds: x.imageIds } : {}),
    shared: false,
  };
}

/** Undefined when nothing is selected, or the selected plan is gone. */
export function curDay(plan: Plan, dayId: string): Day | undefined {
  return plan.days.find((d) => d.id === dayId);
}

export function findExercise(plan: Plan, id: string): Exercise | null {
  for (const day of plan.days) {
    for (const block of day.blocks) {
      const found = block.ex.find((x) => x.id === id);
      if (found) return found;
    }
  }
  return null;
}

/** Every exercise of a plan, block by block. */
export function dayExercises(day: Day): Exercise[] {
  return day.blocks.flatMap((b) => b.ex);
}

/** The progression step the exercise is at; undefined without steps. */
export function currentStep(x: Exercise): ProgressionStep | undefined {
  return x.steps?.[x.step ?? 0];
}

/**
 * The sides an exercise is logged on, with their set counts; a side without sets is left out. The
 * current step's set count replaces the plan's on every side the plan trains. An interval exercise
 * logs no values, only its effort rating, so it has none.
 */
export function exerciseTracks(x: Exercise): { side: Side; count: number }[] {
  if (x.type === 'interval') return [];
  const stepSets = currentStep(x)?.sets;
  if (!x.uni) return [{ side: 'B', count: stepSets ?? x.sets }];
  return [
    { side: 'L' as Side, count: x.setsL },
    { side: 'R' as Side, count: x.setsR },
  ]
    .filter((t) => t.count > 0)
    .map((t) => ({ ...t, count: stepSets ?? t.count }));
}

/**
 * How many warm-up sets lead up to each side's working sets. A type with nothing to ramp has none,
 * whatever the plan kept from before its type was changed.
 */
export function warmupCount(x: Exercise): number {
  return WITH_WARMUP[x.type] ? (x.warmupSets ?? 0) : 0;
}

/** The rep text in force: the current step's, else the plan's. */
export function exerciseReps(x: Exercise): string {
  return currentStep(x)?.reps || x.reps;
}

/**
 * How many rounds an interval exercise runs its timer for: its set count, or the current step's. A
 * left/right exercise (only ever from an import) counts its larger side.
 */
export function intervalRounds(x: Exercise): number {
  const planned = x.uni ? Math.max(x.setsL, x.setsR) : x.sets;
  return currentStep(x)?.sets ?? planned;
}

/** Sets × reps as currently planned, "3 × 8" or "3/2 × 8" for left/right; rounds for intervals. */
export function exerciseSpec(x: Exercise): string {
  if (x.type === 'interval') return `${intervalRounds(x)} Runden`;
  // Looked up by side: exerciseTracks leaves out an untrained side, which would shift R into L.
  const count = (side: Side) => exerciseTracks(x).find((t) => t.side === side)?.count ?? 0;
  const sets = x.uni ? `${count('L')}/${count('R')}` : `${count('B')}`;
  return `${sets} × ${exerciseReps(x)}`;
}

export type PlanRepsHint = { kind: 'single'; reps: number } | { kind: 'range'; reps: number[] };

/**
 * What a plan's rep text suggests for one set: a single count ("8") to prefill, or the counts of a
 * range ("6-8") to offer. Anything else ("max", "8/Seite") suggests nothing.
 */
export function planRepsHint(planReps: string): PlanRepsHint | null {
  const single = /^\s*(\d{1,3})\s*$/.exec(planReps);
  if (single) return { kind: 'single', reps: Number(single[1]) };
  const range = /^\s*(\d{1,3})\s*[-–]\s*(\d{1,3})\s*$/.exec(planReps);
  if (!range) return null;
  const [from, to] = [Number(range[1]), Number(range[2])];
  // A wide range ("5-20") would be a wall of chips; past a handful, typing is quicker.
  if (to <= from || to - from > 5) return null;
  return { kind: 'range', reps: Array.from({ length: to - from + 1 }, (_, i) => from + i) };
}

/**
 * The plans offered when scheduling a session of one type. A plan in `keep` stays listed even if it
 * belongs to another type, so opening an entry that predates the binding never silently drops it.
 */
export function plansForType(
  days: Day[],
  sessionTypeId: string | null,
  keep: string[] = [],
): Day[] {
  return days.filter((d) => d.sessionTypeId === sessionTypeId || keep.includes(d.id));
}

/** Plans grouped by their type, in the order the types are listed; plan order holds within a type. */
export function sortByType(days: Day[], types: SessionType[]): Day[] {
  const rank = new Map(types.map((t, i) => [t.id, i]));
  const of = (d: Day) => rank.get(d.sessionTypeId) ?? types.length;
  return [...days].sort((a, b) => of(a) - of(b));
}

export function addDay(plan: Plan, day: Day): Plan {
  return { ...plan, days: [...plan.days, day] };
}

export function updateDay(
  plan: Plan,
  dayId: string,
  patch: { title: string; short: string; sessionTypeId: string },
): Plan {
  return {
    ...plan,
    days: plan.days.map((d) => (d.id === dayId ? { ...d, ...patch } : d)),
  };
}

export function deleteDay(plan: Plan, dayId: string): Plan {
  return { ...plan, days: plan.days.filter((d) => d.id !== dayId) };
}

function withDay(plan: Plan, dayId: string, updater: (day: Day) => Day): Plan {
  return { ...plan, days: plan.days.map((d) => (d.id === dayId ? updater(d) : d)) };
}

function withBlock(plan: Plan, ref: BlockRef, updater: (block: Block) => Block): Plan {
  return withDay(plan, ref.dayId, (d) => ({
    ...d,
    blocks: d.blocks.map((b, i) => (i === ref.index ? updater(b) : b)),
  }));
}

/** Empty, so the first exercise can come from the library as well as from a blank form. */
export function addBlockToDay(plan: Plan, dayId: string): Plan {
  return withDay(plan, dayId, (d) => ({
    ...d,
    blocks: [...d.blocks, { kind: 'core', name: 'Neuer Block', ex: [] }],
  }));
}

export function deleteBlock(plan: Plan, ref: BlockRef): Plan {
  return withDay(plan, ref.dayId, (d) => ({
    ...d,
    blocks: d.blocks.filter((_, i) => i !== ref.index),
  }));
}

export function moveBlock(plan: Plan, ref: BlockRef, dir: -1 | 1): Plan {
  return withDay(plan, ref.dayId, (d) => {
    const target = ref.index + dir;
    if (target < 0 || target >= d.blocks.length) return d;
    const blocks = [...d.blocks];
    const [item] = blocks.splice(ref.index, 1);
    blocks.splice(target, 0, item);
    return { ...d, blocks };
  });
}

export function setBlockName(plan: Plan, ref: BlockRef, name: string): Plan {
  return withBlock(plan, ref, (b) => ({ ...b, name }));
}

export function setBlockKind(plan: Plan, ref: BlockRef, kind: BlockKind): Plan {
  return withBlock(plan, ref, (b) => ({ ...b, kind }));
}

export function addExercise(plan: Plan, ref: BlockRef): Plan {
  return withBlock(plan, ref, (b) => ({ ...b, ex: [...b.ex, newExercise()] }));
}

/** `imageIds` are the entry's photos as the user's own, which picking it handed back. */
export function addLibraryExercise(
  plan: Plan,
  ref: BlockRef,
  entry: LibraryExercise,
  imageIds: string[] = [],
): Plan {
  return withBlock(plan, ref, (b) => ({
    ...b,
    ex: [...b.ex, exerciseFromLibrary(entry, imageIds)],
  }));
}

export function deleteExercise(plan: Plan, ref: BlockRef, exId: string): Plan {
  return withBlock(plan, ref, (b) => tidyGroups({ ...b, ex: b.ex.filter((x) => x.id !== exId) }));
}

/**
 * Within its group, an exercise swaps places with its neighbour. Anywhere else it moves as part of
 * what it stands in, a whole group or itself, past the next such unit, so groups never get split.
 */
export function moveExercise(plan: Plan, ref: BlockRef, exId: string, dir: -1 | 1): Plan {
  return withBlock(plan, ref, (b) => {
    const idx = b.ex.findIndex((x) => x.id === exId);
    const x = b.ex[idx];
    const neighbour = b.ex[idx + dir];
    if (!x || !neighbour) return b;
    if (x.groupId && neighbour.groupId === x.groupId) {
      const ex = [...b.ex];
      [ex[idx], ex[idx + dir]] = [neighbour, x];
      return { ...b, ex };
    }
    const segments = blockSegments(b);
    const at = segments.findIndex((s) => s.ex.includes(x));
    const [segment] = segments.splice(at, 1);
    segments.splice(at + dir, 0, segment);
    return { ...b, ex: segments.flatMap((s) => s.ex) };
  });
}

/** A stretch of a block's exercises: a group's members, or one exercise on its own. */
export interface BlockSegment {
  group?: ExerciseGroup;
  ex: Exercise[];
}

/** The block's exercises in order, each group's members gathered into one segment. */
export function blockSegments(block: Block): BlockSegment[] {
  const segments: BlockSegment[] = [];
  for (const x of block.ex) {
    const last = segments[segments.length - 1];
    if (x.groupId && last?.group?.id === x.groupId) last.ex.push(x);
    else segments.push({ group: block.groups?.find((g) => g.id === x.groupId), ex: [x] });
  }
  return segments;
}

/** The group an exercise of the plan is in, with all its members; undefined when it is alone. */
export function exerciseGroupOf(
  day: Day,
  exId: string,
): { group: ExerciseGroup; members: Exercise[] } | undefined {
  for (const block of day.blocks) {
    const segment = blockSegments(block).find((s) => s.ex.some((x) => x.id === exId));
    if (segment) return segment.group && { group: segment.group, members: segment.ex };
  }
  return undefined;
}

/**
 * Brings a block's groups back in line after an edit: a group split apart keeps its id on its first
 * run of members and hands a copy to each later run, a run of one leaves its group, and a group
 * without members goes. Kept as [] once empty, so the backend can tell a removed group apart.
 */
function tidyGroups(block: Block): Block {
  const groups: ExerciseGroup[] = [];
  const ex = blockSegments(block).flatMap(({ group, ex: run }) => {
    if (!group || run.length < 2) {
      return run.map((x) => (x.groupId ? { ...x, groupId: undefined } : x));
    }
    const id = groups.some((g) => g.id === group.id) ? uid() : group.id;
    groups.push({ ...group, id });
    return run.map((x) => ({ ...x, groupId: id }));
  });
  return { ...block, ex, groups };
}

/** The set count a group's members share; a left/right member has it on each side. */
function setCount(x: Exercise): number {
  return x.uni ? x.setsL : x.sets;
}

function withSetCount(x: Exercise, count: number): Exercise {
  return x.uni ? { ...x, setsL: count, setsR: count } : { ...x, sets: count };
}

/** An interval exercise runs a timer of its own, so it is never done in turns with another. */
export function canLinkWithNext(block: Block, exId: string): boolean {
  const idx = block.ex.findIndex((x) => x.id === exId);
  const [x, next] = [block.ex[idx], block.ex[idx + 1]];
  if (!x || !next || x.type === 'interval' || next.type === 'interval') return false;
  return !x.groupId || x.groupId !== next.groupId;
}

/**
 * Does the exercise in turns with the one after it. The two start a group, or the one on its own
 * joins the other's, or two groups merge into the upper one. Whoever joins takes on the group's set
 * count, since a round has one set of every member.
 */
export function linkWithNext(plan: Plan, ref: BlockRef, exId: string): Plan {
  return withBlock(plan, ref, (b) => {
    if (!canLinkWithNext(b, exId)) return b;
    const idx = b.ex.findIndex((x) => x.id === exId);
    const [x, next] = [b.ex[idx], b.ex[idx + 1]];
    const from = x.groupId || !next.groupId ? x : next;
    const id = from.groupId ?? uid();
    const absorbed = [x.groupId, next.groupId].filter((g) => g && g !== id);
    const joins = (y: Exercise) =>
      y === x || y === next || (y.groupId !== undefined && [id, ...absorbed].includes(y.groupId));
    const groups = (b.groups ?? []).filter((g) => !absorbed.includes(g.id));
    return tidyGroups({
      ...b,
      ex: b.ex.map((y) => (joins(y) ? { ...withSetCount(y, setCount(from)), groupId: id } : y)),
      groups: groups.some((g) => g.id === id) ? groups : [...groups, { id }],
    });
  });
}

/** Splits the exercise's group between it and the next; the members after it keep the rest time. */
export function unlinkFromNext(plan: Plan, ref: BlockRef, exId: string): Plan {
  return withBlock(plan, ref, (b) => {
    const idx = b.ex.findIndex((x) => x.id === exId);
    const groupId = b.ex[idx]?.groupId;
    if (!groupId || b.ex[idx + 1]?.groupId !== groupId) return b;
    const group = b.groups?.find((g) => g.id === groupId);
    const id = uid();
    return tidyGroups({
      ...b,
      ex: b.ex.map((y, i) => (i > idx && y.groupId === groupId ? { ...y, groupId: id } : y)),
      groups: [...(b.groups ?? []), { ...group, id }],
    });
  });
}

/** 0 or undefined runs no rest timer after the group's rounds. */
export function setGroupRest(
  plan: Plan,
  ref: BlockRef,
  groupId: string,
  restSec: number | undefined,
): Plan {
  const clamped = Math.min(MAX_GROUP_REST_SEC, Math.max(0, Math.round(restSec ?? 0) || 0));
  return withBlock(plan, ref, (b) => ({
    ...b,
    groups: (b.groups ?? []).map((g) =>
      g.id === groupId ? { ...g, restSec: clamped || undefined } : g,
    ),
  }));
}

export type ExerciseTextField = 'name' | 'reps' | 'note' | 'desc';

export type ExerciseSetsField = 'sets' | 'setsL' | 'setsR';

function convertUni(x: Exercise, uni: boolean): Exercise {
  if (x.uni === uni) return x;
  const {
    id,
    name,
    type,
    reps,
    note,
    desc,
    imageIds,
    steps,
    step,
    timerId,
    warmupSets,
    restSec,
    groupId,
  } = x;
  const base = {
    id,
    name,
    type,
    reps,
    note,
    desc,
    imageIds,
    steps,
    step,
    timerId,
    warmupSets,
    restSec,
    groupId,
  };
  if (uni) {
    const fallback = (x as BilateralExercise).sets || 3;
    return { ...base, uni: true, setsL: fallback, setsR: fallback };
  }
  const ux = x as UnilateralExercise;
  const fallback = Math.max(ux.setsL || 0, ux.setsR || 0) || 3;
  return { ...base, uni: false, sets: fallback };
}

function withExercise(
  plan: Plan,
  ref: BlockRef,
  exId: string,
  updater: (exercise: Exercise) => Exercise,
): Plan {
  return withBlock(plan, ref, (b) => ({
    ...b,
    ex: b.ex.map((x) => (x.id === exId ? updater(x) : x)),
  }));
}

export function setExerciseUni(plan: Plan, ref: BlockRef, exId: string, uni: boolean): Plan {
  return withExercise(plan, ref, exId, (x) => convertUni(x, uni));
}

/**
 * An interval exercise runs one timer for both sides, so it becomes bilateral, and leaves its
 * group; any other type has no timer, so the link is dropped on the way out.
 */
export function setExerciseType(
  plan: Plan,
  ref: BlockRef,
  exId: string,
  type: Exercise['type'],
): Plan {
  const typed = withExercise(plan, ref, exId, (x) => {
    if (type === 'interval') return { ...convertUni(x, false), type, groupId: undefined };
    return { ...x, type, timerId: undefined };
  });
  return type === 'interval' ? withBlock(typed, ref, tidyGroups) : typed;
}

/** Undefined unlinks the timer. */
export function setExerciseTimer(
  plan: Plan,
  ref: BlockRef,
  exId: string,
  timerId: string | undefined,
): Plan {
  return withExercise(plan, ref, exId, (x) => ({ ...x, timerId }));
}

/** How many exercises across all plans run this timer. */
export function timerUses(plan: Plan, timerId: string): number {
  return plan.days.flatMap(dayExercises).filter((x) => x.timerId === timerId).length;
}

/**
 * Unlinks a deleted timer everywhere. The backend has already done the same to its rows, but the
 * next save sends this plan, and a dead id in it would be refused.
 */
export function clearTimer(plan: Plan, timerId: string): Plan {
  return {
    ...plan,
    days: plan.days.map((d) => ({
      ...d,
      blocks: d.blocks.map((b) => ({
        ...b,
        ex: b.ex.map((x) => (x.timerId === timerId ? { ...x, timerId: undefined } : x)),
      })),
    })),
  };
}

export function setExerciseText(
  plan: Plan,
  ref: BlockRef,
  exId: string,
  field: ExerciseTextField,
  value: string,
): Plan {
  return withExercise(plan, ref, exId, (x) => ({ ...x, [field]: value }));
}

/** Appends after the photos already there, so a new picture never reorders the old ones. */
export function addExerciseImages(
  plan: Plan,
  ref: BlockRef,
  exId: string,
  imageIds: string[],
): Plan {
  return withExercise(plan, ref, exId, (x) => ({
    ...x,
    imageIds: [...(x.imageIds ?? []), ...imageIds],
  }));
}

/** The backend collects the picture itself once nothing points at it any more. */
export function removeExerciseImage(
  plan: Plan,
  ref: BlockRef,
  exId: string,
  imageId: string,
): Plan {
  return withExercise(plan, ref, exId, (x) => ({
    ...x,
    imageIds: (x.imageIds ?? []).filter((id) => id !== imageId),
  }));
}

export function setExerciseSets(
  plan: Plan,
  ref: BlockRef,
  exId: string,
  field: ExerciseSetsField,
  value: number,
): Plan {
  const clamped = Math.min(99, Math.max(0, value || 0));
  return withBlock(plan, ref, (b) => {
    const groupId = b.ex.find((x) => x.id === exId)?.groupId;
    return {
      ...b,
      ex: b.ex.map((x) => {
        // A round has one set of every member, so the whole group, both sides each, changes along.
        if (groupId && x.groupId === groupId) return withSetCount(x, clamped);
        return x.id === exId ? ({ ...x, [field]: clamped } as Exercise) : x;
      }),
    };
  });
}

/** Kept as 0 rather than dropped: the backend reads a missing count as a client predating it. */
export function setExerciseWarmupSets(
  plan: Plan,
  ref: BlockRef,
  exId: string,
  value: number,
): Plan {
  const clamped = Math.min(MAX_WARMUP_SETS, Math.max(0, Math.trunc(value) || 0));
  return withExercise(plan, ref, exId, (x) => ({ ...x, warmupSets: clamped }));
}

/** Kept as 0 rather than dropped, like the warm-up count. */
export function setExerciseRest(plan: Plan, ref: BlockRef, exId: string, value: number): Plan {
  const clamped = Math.min(MAX_EXERCISE_REST_SEC, Math.max(0, Math.round(value) || 0));
  return withExercise(plan, ref, exId, (x) => ({ ...x, restSec: clamped }));
}

export type StepField = 'name' | 'sets' | 'reps' | 'text' | 'target';

/** A new step after the last, named for the week it would usually be: W1, W2, … */
export function addExerciseStep(plan: Plan, ref: BlockRef, exId: string): Plan {
  return withExercise(plan, ref, exId, (x) => {
    const steps = x.steps ?? [];
    if (steps.length >= MAX_STEPS) return x;
    // The first free name, not the count: ratings find their step by name, so two must not share one.
    let n = steps.length + 1;
    while (steps.some((s) => s.name === `W${n}`)) n++;
    return { ...x, steps: [...steps, { name: `W${n}` }], step: x.step ?? 0 };
  });
}

/** An emptied field falls back to the plan's value, so it is dropped rather than kept as ''. */
export function setExerciseStepField(
  plan: Plan,
  ref: BlockRef,
  exId: string,
  index: number,
  field: StepField,
  value: string,
): Plan {
  return withExercise(plan, ref, exId, (x) => ({
    ...x,
    steps: (x.steps ?? []).map((s, i) => {
      if (i !== index) return s;
      if (field === 'name') return { ...s, name: value };
      const next = { ...s };
      if (value.trim() === '') delete next[field];
      else if (field === 'sets')
        next.sets = Math.min(99, Math.max(0, Math.round(Number(value)) || 0));
      else next[field] = value;
      return next;
    }),
  }));
}

/** Keeps the exercise on the step it was at; removing that step lands on the one taking its place. */
export function removeExerciseStep(plan: Plan, ref: BlockRef, exId: string, index: number): Plan {
  return withExercise(plan, ref, exId, (x) => {
    const steps = (x.steps ?? []).filter((_, i) => i !== index);
    if (!steps.length) return { ...x, steps: [], step: undefined };
    const at = x.step ?? 0;
    const step = Math.min(index < at ? at - 1 : at, steps.length - 1);
    return { ...x, steps, step };
  });
}

export function setExerciseStep(plan: Plan, ref: BlockRef, exId: string, index: number): Plan {
  return withExercise(plan, ref, exId, (x) =>
    index >= 0 && index < (x.steps?.length ?? 0) ? { ...x, step: index } : x,
  );
}

export function addWarmupItem(plan: Plan): Plan {
  return { ...plan, warmup: [...plan.warmup, 'Neuer Punkt'] };
}

export function deleteWarmupItem(plan: Plan, index: number): Plan {
  return { ...plan, warmup: plan.warmup.filter((_, i) => i !== index) };
}

export function moveWarmupItem(plan: Plan, index: number, dir: -1 | 1): Plan {
  const target = index + dir;
  if (target < 0 || target >= plan.warmup.length) return plan;
  const warmup = [...plan.warmup];
  const [item] = warmup.splice(index, 1);
  warmup.splice(target, 0, item);
  return { ...plan, warmup };
}

export function setWarmupText(plan: Plan, index: number, value: string): Plan {
  return { ...plan, warmup: plan.warmup.map((w, i) => (i === index ? value : w)) };
}
