import { describe, expect, it } from 'vitest';
import type { Plan, SessionType } from '../types';
import { MAX_LEN } from '../data/constants';
import {
  importedTypeLabels,
  matchSessionType,
  mergeImport,
  parsePlanImport,
  toDays,
  type ImportedPlan,
} from './planImport';
import guideFile from '../../public/plan-import.md?raw';
import exampleFile from '../../public/plan-import-example.json?raw';

const VALID = {
  warmup: ['Hip circles 10x', 'Cat-cow'],
  days: [
    {
      short: 'A',
      title: 'Unterkörper',
      sessionType: 'Kraft',
      blocks: [
        {
          kind: 'kraft',
          name: 'Kraft',
          ex: [
            { name: 'Kniebeuge', type: 'kg', uni: false, sets: 4, reps: '6-8', note: 'RPE 8' },
            { name: 'Split Squat', type: 'kg', uni: true, setsL: 3, setsR: 3, reps: 8 },
          ],
        },
      ],
    },
  ],
  schedule: 'Mo/Do',
};

function parse(data: unknown) {
  return parsePlanImport(JSON.stringify(data));
}

function parsed(data: unknown = VALID): ImportedPlan {
  const result = parse(data);
  if (!result.ok) throw new Error(result.errors.join('\n'));
  return result.plan;
}

describe('parsePlanImport', () => {
  it('reads the documented format and ignores unknown keys like schedule', () => {
    const plan = parsed();
    expect(plan.warmup).toEqual(['Hip circles 10x', 'Cat-cow']);
    expect(plan.days).toHaveLength(1);
    const [squat, split] = plan.days[0].blocks[0].ex;
    expect(squat).toMatchObject({ name: 'Kniebeuge', uni: false, sets: 4, note: 'RPE 8' });
    expect(split).toMatchObject({ uni: true, setsL: 3, setsR: 3, reps: '8' });
    expect(squat.id).not.toBe(split.id);
  });

  it('treats a missing uni as bilateral', () => {
    const data = structuredClone(VALID);
    const ex = data.days[0].blocks[0].ex[0] as Record<string, unknown>;
    delete ex.uni;
    expect(parsed(data).days[0].blocks[0].ex[0]).toMatchObject({ uni: false, sets: 4 });
  });

  it('rejects text that is not JSON', () => {
    expect(parsePlanImport('{ days: ')).toEqual({ ok: false, errors: ['Kein gültiges JSON.'] });
  });

  it('collects every problem instead of stopping at the first', () => {
    const data = structuredClone(VALID) as Record<string, unknown>;
    const day = (data.days as Record<string, unknown>[])[0];
    day.short = '';
    const block = (day.blocks as Record<string, unknown>[])[0];
    block.kind = 'cardio';
    const [squat, split] = block.ex as Record<string, unknown>[];
    squat.type = 'lbs';
    delete split.setsR;

    const result = parse(data);
    expect(result.ok).toBe(false);
    if (result.ok) return;
    expect(result.errors).toHaveLength(4);
    expect(result.errors.join('\n')).toMatch(/short: fehlt/);
    expect(result.errors.join('\n')).toMatch(/kind: einer von/);
    expect(result.errors.join('\n')).toMatch(/Kniebeuge.*type/);
    expect(result.errors.join('\n')).toMatch(/Split Squat.*setsR/);
  });

  it('refuses a type or kind that only an object’s prototype knows', () => {
    const data = structuredClone(VALID) as Record<string, unknown>;
    const block = (data.days as { blocks: Record<string, unknown>[] }[])[0].blocks[0];
    block.kind = 'constructor';
    (block.ex as Record<string, unknown>[])[0].type = 'toString';

    const result = parse(data);
    expect(result.ok).toBe(false);
    if (result.ok) return;
    expect(result.errors).toHaveLength(2);
    expect(result.errors.join('\n')).toMatch(/kind: einer von/);
    expect(result.errors.join('\n')).toMatch(/Kniebeuge.*type/);
  });

  it('enforces the database limits', () => {
    const data = structuredClone(VALID);
    data.days[0].short = 'x'.repeat(33);
    data.days[0].blocks[0].ex[0].sets = 100;
    const result = parse(data);
    expect(result.ok).toBe(false);
    if (!result.ok) expect(result.errors).toHaveLength(2);
  });

  it('enforces the save limits on note, desc and warm-up items', () => {
    const data = structuredClone(VALID) as Record<string, unknown>;
    const ex = (data.days as { blocks: { ex: Record<string, unknown>[] }[] }[])[0].blocks[0].ex[0];
    ex.note = 'x'.repeat(MAX_LEN.note);
    ex.desc = 'x'.repeat(MAX_LEN.desc);
    data.warmup = ['x'.repeat(MAX_LEN.warmup)];
    expect(parse(data).ok).toBe(true);

    ex.note = 'x'.repeat(MAX_LEN.note + 1);
    ex.desc = 'x'.repeat(MAX_LEN.desc + 1);
    data.warmup = ['x'.repeat(MAX_LEN.warmup + 1)];
    const result = parse(data);
    expect(result.ok).toBe(false);
    if (result.ok) return;
    expect(result.errors).toEqual([
      `warmup 1: höchstens ${MAX_LEN.warmup} Zeichen.`,
      `Tag 1 („Unterkörper“), Block 1, Übung 1 („Kniebeuge“) note: höchstens ${MAX_LEN.note} Zeichen.`,
      `Tag 1 („Unterkörper“), Block 1, Übung 1 („Kniebeuge“) desc: höchstens ${MAX_LEN.desc} Zeichen.`,
    ]);
  });

  it('reads warm-up sets and refuses a count outside 0 to 10', () => {
    const data = structuredClone(VALID);
    (data.days[0].blocks[0].ex[0] as Record<string, unknown>).warmupSets = 2;
    expect(parsed(data).days[0].blocks[0].ex[0]).toMatchObject({ warmupSets: 2 });

    (data.days[0].blocks[0].ex[0] as Record<string, unknown>).warmupSets = 11;
    const result = parse(data);
    expect(result.ok).toBe(false);
    if (!result.ok) expect(result.errors.join('\n')).toMatch(/Kniebeuge.*warmupSets/);
  });

  it('requires at least one day', () => {
    expect(parse({ warmup: [] }).ok).toBe(false);
    expect(parse({ days: [] }).ok).toBe(false);
  });
});

describe('session types', () => {
  const types: SessionType[] = [
    { id: 'laufen', label: 'Laufen', custom: false },
    { id: 'kraft', label: 'Kraft', custom: false },
  ];

  it('matches labels ignoring case and spaces, but nothing looser', () => {
    expect(matchSessionType(' kraft ', types)?.id).toBe('kraft');
    expect(matchSessionType('Krafttraining', types)).toBeUndefined();
    expect(matchSessionType('', types)).toBeUndefined();
  });

  it('lists each label once, with a missing one as empty', () => {
    const data = structuredClone(VALID);
    data.days.push({ ...data.days[0], sessionType: 'Kraft' });
    data.days.push({ ...data.days[0], sessionType: undefined as unknown as string });
    expect(importedTypeLabels(parsed(data))).toEqual(['Kraft', '']);
  });
});

describe('mergeImport', () => {
  const existing: Plan = {
    warmup: ['cat-cow', 'Seilspringen'],
    days: [{ id: 'old', short: 'X', title: 'Alt', sessionTypeId: 'laufen', blocks: [] }],
  };

  it('appends the days with fresh ids and the chosen type, keeping existing ones', () => {
    const days = toDays(parsed(), new Map([['Kraft', 'kraft']]));
    const plan = mergeImport(existing, days, []);
    expect(plan.days.map((d) => d.title)).toEqual(['Alt', 'Unterkörper']);
    expect(days[0]).toMatchObject({ sessionTypeId: 'kraft', short: 'A' });
    expect(days[0].id).not.toBe('old');
    expect(days[0]).not.toHaveProperty('sessionType');
  });
  it('only adds warmup items that are not on the list yet', () => {
    const plan = mergeImport(existing, [], parsed().warmup);
    expect(plan.warmup).toEqual(['cat-cow', 'Seilspringen', 'Hip circles 10x']);
  });
});

describe('downloadable import files', () => {
  it('ship an example that imports cleanly', () => {
    expect(parsePlanImport(exampleFile)).toMatchObject({ ok: true });
  });

  it('keep the example file identical to the one in the guide', () => {
    const inGuide = guideFile.match(/```json\n([\s\S]*?)\n```/)?.[1];
    expect(inGuide && JSON.parse(inGuide)).toEqual(JSON.parse(exampleFile));
  });
});
