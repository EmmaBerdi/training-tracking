import type { Day, Plan } from '../types';
import { curDay } from './planOps';
import { sameData } from './syncMerge';

/**
 * A plan being edited. Its changes stay here, out of the state the sync sends, until they are
 * saved all at once.
 */
export interface PlanDraft {
  day: Day;
  /** Shared by every plan, but edited alongside each. */
  warmup: string[];
  /** What the edit started from; no day for a plan made in this edit, which the state lacks. */
  original: { day: Day | null; warmup: string[] };
}

export function startDraft(plan: Plan, dayId: string): PlanDraft | null {
  const day = curDay(plan, dayId);
  return day ? { day, warmup: plan.warmup, original: { day, warmup: plan.warmup } } : null;
}

export function newPlanDraft(plan: Plan, day: Day): PlanDraft {
  return { day, warmup: plan.warmup, original: { day: null, warmup: plan.warmup } };
}

/** Runs a plan edit on the draft, as if its plan were the only one. */
export function editDraft(draft: PlanDraft, updater: (plan: Plan) => Plan): PlanDraft {
  return { ...draft, ...editAlone(draft.day, draft.warmup, updater) };
}

/**
 * For an edit already saved outside the draft, such as a deleted timer: what the draft started from
 * takes it too, so it doesn't count as a change, and saving can't bring back what it removed.
 */
export function editDraftAndOriginal(draft: PlanDraft, updater: (plan: Plan) => Plan): PlanDraft {
  const { day, warmup } = draft.original;
  return {
    ...editDraft(draft, updater),
    original: day ? editAlone(day, warmup, updater) : draft.original,
  };
}

function editAlone(day: Day, warmup: string[], updater: (plan: Plan) => Plan) {
  const edited = updater({ warmup, days: [day] });
  return { day: curDay(edited, day.id) ?? day, warmup: edited.warmup };
}

export function draftChanged(draft: PlanDraft): boolean {
  const { original } = draft;
  return (
    original.day === null ||
    !sameData(draft.day, original.day) ||
    !sameData(draft.warmup, original.warmup)
  );
}

/** The plan as the editor shows it: the draft's version of its plan and of the warm-up. */
export function showDraft(plan: Plan, draft: PlanDraft): Plan {
  return { warmup: draft.warmup, days: withDay(plan.days, draft.day) };
}

/**
 * The plan with the draft saved into it. Only what the draft changed is taken, so whatever another
 * device saved meanwhile — other plans, an untouched warm-up — stays.
 */
export function saveDraft(plan: Plan, draft: PlanDraft): Plan {
  const { original } = draft;
  return {
    warmup: sameData(draft.warmup, original.warmup) ? plan.warmup : draft.warmup,
    days:
      original.day && sameData(draft.day, original.day) ? plan.days : withDay(plan.days, draft.day),
  };
}

/** Replaces the plan in place, or adds it at the end: new, or deleted elsewhere meanwhile. */
function withDay(days: Day[], day: Day): Day[] {
  return days.some((d) => d.id === day.id)
    ? days.map((d) => (d.id === day.id ? day : d))
    : [...days, day];
}
