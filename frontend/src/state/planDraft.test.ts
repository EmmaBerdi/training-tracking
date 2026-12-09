import { describe, expect, it } from 'vitest';
import type { Day, Plan } from '../types';
import {
  draftChanged,
  editDraft,
  editDraftAndOriginal,
  newPlanDraft,
  saveDraft,
  showDraft,
  startDraft,
  type PlanDraft,
} from './planDraft';
import * as planOps from './planOps';

function day(id: string, title = id): Day {
  return { id, short: id.toUpperCase(), title, sessionTypeId: 'kraft', blocks: [] };
}

function plan(days: Day[], warmup: string[] = []): Plan {
  return { warmup, days };
}

function draftOf(p: Plan, dayId: string): PlanDraft {
  const draft = startDraft(p, dayId);
  if (!draft) throw new Error(`no plan ${dayId}`);
  return draft;
}

const retitle = (dayId: string, title: string) => (p: Plan) =>
  planOps.updateDay(p, dayId, { title, short: dayId.toUpperCase(), sessionTypeId: 'kraft' });

describe('editing a plan as a draft', () => {
  it('starts on the plan and is unchanged until edited', () => {
    const draft = draftOf(plan([day('mo'), day('di')], ['Seilspringen']), 'mo');

    expect(draft.day).toEqual(day('mo'));
    expect(draft.warmup).toEqual(['Seilspringen']);
    expect(draftChanged(draft)).toBe(false);
  });

  it('has nothing to start on for a plan that does not exist', () => {
    expect(startDraft(plan([day('mo')]), 'xx')).toBeNull();
  });

  it('applies plan edits to its own copy only', () => {
    const p = plan([day('mo')]);
    const draft = editDraft(draftOf(p, 'mo'), (q) => planOps.addBlockToDay(q, 'mo'));

    expect(draft.day.blocks).toHaveLength(1);
    expect(p.days[0].blocks).toHaveLength(0);
    expect(draftChanged(draft)).toBe(true);
  });

  it('takes warm-up edits too', () => {
    const draft = editDraft(draftOf(plan([day('mo')]), 'mo'), planOps.addWarmupItem);

    expect(draft.warmup).toHaveLength(1);
    expect(draftChanged(draft)).toBe(true);
  });

  it('counts an edit undone by hand as no change', () => {
    const start = draftOf(plan([day('mo', 'Kraft')]), 'mo');
    const draft = editDraft(editDraft(start, retitle('mo', 'Kraft A')), retitle('mo', 'Kraft'));

    expect(draftChanged(draft)).toBe(false);
  });

  it('takes an edit saved elsewhere without counting it as a change', () => {
    const withTimer: Day = {
      ...day('mo'),
      blocks: [
        {
          kind: 'ausdauer',
          name: 'Intervalle',
          ex: [
            {
              id: 'row',
              name: 'Rudern',
              type: 'interval',
              reps: '',
              uni: false,
              sets: 1,
              timerId: 't1',
            },
          ],
        },
      ],
    };
    const draft = editDraftAndOriginal(draftOf(plan([withTimer]), 'mo'), (p) =>
      planOps.clearTimer(p, 't1'),
    );

    expect(draft.day.blocks[0].ex[0].timerId).toBeUndefined();
    expect(draftChanged(draft)).toBe(false);
  });

  it('always counts a new plan as a change', () => {
    expect(draftChanged(newPlanDraft(plan([]), day('neu')))).toBe(true);
  });
});

describe('showing a draft', () => {
  it("shows the draft's version of its plan and warm-up, the rest as they are", () => {
    const p = plan([day('mo'), day('di')], ['Seilspringen']);
    const draft = editDraft(draftOf(p, 'mo'), retitle('mo', 'Montag'));
    const warmup = ['Seilspringen', 'Rudern'];

    expect(showDraft(p, { ...draft, warmup })).toEqual(
      plan([day('mo', 'Montag'), day('di')], warmup),
    );
  });

  it('shows a new plan after the others', () => {
    const p = plan([day('mo')]);

    expect(showDraft(p, newPlanDraft(p, day('neu'))).days).toEqual([day('mo'), day('neu')]);
  });
});

describe('saving a draft', () => {
  it('puts the edited plan in its place', () => {
    const p = plan([day('mo'), day('di')]);
    const draft = editDraft(draftOf(p, 'mo'), retitle('mo', 'Montag'));

    expect(saveDraft(p, draft).days).toEqual([day('mo', 'Montag'), day('di')]);
  });

  it('adds a new plan at the end', () => {
    const p = plan([day('mo')]);

    expect(saveDraft(p, newPlanDraft(p, day('neu'))).days).toEqual([day('mo'), day('neu')]);
  });

  it('keeps what another device saved meanwhile to other plans and an untouched warm-up', () => {
    const start = plan([day('mo'), day('di')], ['Seilspringen']);
    const draft = editDraft(draftOf(start, 'mo'), retitle('mo', 'Montag'));
    const meanwhile = plan([day('mo'), day('di', 'Dienstag'), day('mi')], ['Rudern']);

    expect(saveDraft(meanwhile, draft)).toEqual(
      plan([day('mo', 'Montag'), day('di', 'Dienstag'), day('mi')], ['Rudern']),
    );
  });

  it("leaves a plan it didn't change as the other device saved it", () => {
    const start = plan([day('mo')], ['Seilspringen']);
    const draft = editDraft(draftOf(start, 'mo'), (p) => planOps.setWarmupText(p, 0, 'Rudern'));
    const meanwhile = plan([day('mo', 'Montag')], ['Seilspringen']);

    expect(saveDraft(meanwhile, draft)).toEqual(plan([day('mo', 'Montag')], ['Rudern']));
  });

  it('brings back a plan deleted elsewhere while it was being edited', () => {
    const draft = editDraft(draftOf(plan([day('mo')]), 'mo'), retitle('mo', 'Montag'));

    expect(saveDraft(plan([]), draft).days).toEqual([day('mo', 'Montag')]);
  });
});
