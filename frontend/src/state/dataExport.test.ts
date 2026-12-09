import { describe, expect, it } from 'vitest';
import type { BlockKind, Exercise, Plan, SessionType, WorkoutLog } from '../types';
import { logsCsv, logsJson, plansJson } from './dataExport';
import { kindLabelKey, parsePlanImport, toDays } from './planImport';

const types: SessionType[] = [{ id: 't-kraft', label: 'Kraft', custom: false }];
const kinds: BlockKind[] = [
  { id: 'k-kraft', key: 'kraft', label: 'Kraft', color: '#c44', custom: false },
  { id: 'k-mob', label: 'Mobility', color: '#44aa44', custom: true },
];

const plan: Plan = {
  warmup: ['Seilspringen'],
  days: [
    {
      id: 'a',
      short: 'A',
      title: 'Beine',
      sessionTypeId: 't-kraft',
      blocks: [
        {
          kindId: 'k-kraft',
          kind: 'kraft',
          name: 'Haupt',
          groups: [{ id: 'g-random', restSec: 120 }],
          ex: [
            {
              id: 'squat',
              name: 'Kniebeuge',
              type: 'kg',
              reps: '5',
              uni: false,
              sets: 3,
              warmupSets: 2,
              restSec: 90,
              note: 'tief',
              steps: [{ name: 'W1', sets: 0, target: '60' }, { name: 'W2' }],
              step: 1,
              imageIds: ['img-1'],
              groupId: 'g-random',
            },
            {
              id: 'lunge',
              name: 'Ausfallschritt',
              type: 'bw',
              reps: '',
              uni: true,
              setsL: 3,
              setsR: 3,
              groupId: 'g-random',
            },
          ],
        },
        {
          kindId: 'k-mob',
          name: '',
          ex: [
            {
              id: 'hiit',
              name: 'Intervalle',
              type: 'interval',
              reps: '1',
              uni: false,
              sets: 4,
              timerId: 'tm',
            },
          ],
        },
      ],
    },
  ],
};

describe('plans as a file', () => {
  const file = JSON.parse(plansJson(plan, types, kinds));

  it('writes the import format, with names for activity, own kind and groups', () => {
    expect(file.warmup).toEqual(['Seilspringen']);
    expect(file.days[0]).toMatchObject({ short: 'A', title: 'Beine', sessionType: 'Kraft' });
    const [main, mob] = file.days[0].blocks;
    expect(main).toMatchObject({ kind: 'kraft', groups: [{ id: '1', restSec: 120 }] });
    expect(main.ex[0]).toEqual({
      name: 'Kniebeuge',
      type: 'kg',
      sets: 3,
      reps: '5',
      note: 'tief',
      warmupSets: 2,
      restSec: 90,
      steps: [{ name: 'W1', target: '60', sets: 0 }, { name: 'W2' }],
      step: 1,
      group: '1',
    });
    expect(main.ex[1]).toMatchObject({ uni: true, setsL: 3, setsR: 3, group: '1' });
    expect(mob).toMatchObject({ ownKind: { label: 'Mobility', color: '#44aa44' } });
    expect(mob).not.toHaveProperty('kind');
  });

  it('leaves photos and timers behind', () => {
    const text = plansJson(plan, types, kinds);
    expect(text).not.toContain('img-1');
    expect(text).not.toContain('"tm"');
  });

  it('imports again into the same plan, apart from ids, photos and timers', () => {
    const result = parsePlanImport(plansJson(plan, types, kinds));
    if (!result.ok) throw new Error(result.errors.join('\n'));
    const [day] = toDays(
      result.plan,
      new Map([['Kraft', 't-kraft']]),
      new Map([[kindLabelKey('Mobility'), kinds[1]]]),
    );
    const [main, mob] = day.blocks;
    const groupId = main.groups![0].id;
    expect(main.ex.map((x) => x.groupId)).toEqual([groupId, groupId]);
    const strip = (x: Exercise) => {
      const kept: Partial<Exercise> = { ...x };
      for (const key of ['id', 'imageIds', 'timerId', 'groupId'] as const) delete kept[key];
      return kept;
    };
    const original = plan.days[0].blocks;
    expect(main.ex.map(strip)).toEqual(original[0].ex.map(strip));
    expect(mob.ex.map(strip)).toEqual(original[1].ex.map(strip));
    expect(main.groups).toEqual([{ id: groupId, restSec: 120 }]);
    expect(mob).toMatchObject({ kindId: 'k-mob', name: '' });
  });
});

const logs: WorkoutLog[] = [
  {
    date: '2026-11-09',
    dayId: 'a',
    vals: { squat: { B: ['=1+1', '62.5'] }, lunge: { L: ['10'] } },
    reps: { squat: { B: ['5', '4'] } },
    warmupVals: { squat: { B: ['40'] } },
    ratings: { hiit: { effort: 'schwer', step: 'W2' } },
    warm: [],
  },
  { date: '2026-11-02', dayId: 'gone', vals: { x: { B: ['1'] } }, warm: [] },
];

describe('logs as a file', () => {
  it('writes every set oldest workout first, with names and counted from 1', () => {
    const { workouts } = JSON.parse(logsJson(plan, logs, types));
    expect(workouts.map((w: { date: string }) => w.date)).toEqual(['2026-11-02', '2026-11-09']);
    expect(workouts[0]).toEqual({ date: '2026-11-02', plan: null, activity: null, exercises: [] });
    expect(workouts[1].plan).toBe('Beine');
    expect(workouts[1].activity).toBe('Kraft');
    expect(workouts[1].exercises).toEqual([
      {
        name: 'Kniebeuge',
        type: 'kg',
        sets: [
          { side: 'B', kind: 'warmup', set: 1, value: '40' },
          { side: 'B', kind: 'work', set: 1, value: '=1+1', reps: '5' },
          { side: 'B', kind: 'work', set: 2, value: '62.5', reps: '4' },
        ],
      },
      {
        name: 'Ausfallschritt',
        type: 'bw',
        sets: [{ side: 'L', kind: 'work', set: 1, value: '10' }],
      },
      { name: 'Intervalle', type: 'interval', effort: 'schwer', step: 'W2', sets: [] },
    ]);
  });

  it('writes a semicolon table for Excel, with formulas defused', () => {
    const csv = logsCsv(plan, logs, types);
    expect(csv.startsWith('﻿')).toBe(true);
    const rows = csv.slice(1).trimEnd().split('\r\n');
    expect(rows[0]).toBe('Datum;Plan;Aktivität;Übung;Einheit;Seite;Art;Satz;Wert;Wdh;Gefühl');
    expect(rows.slice(1)).toEqual([
      '2026-11-09;Beine;Kraft;Kniebeuge;kg;beidseitig;Aufwärmsatz;1;40;;',
      "2026-11-09;Beine;Kraft;Kniebeuge;kg;beidseitig;Arbeitssatz;1;'=1+1;5;",
      '2026-11-09;Beine;Kraft;Kniebeuge;kg;beidseitig;Arbeitssatz;2;62.5;4;',
      '2026-11-09;Beine;Kraft;Ausfallschritt;Wdh;links;Arbeitssatz;1;10;;',
      '2026-11-09;Beine;Kraft;Intervalle;Intervall;;;;;;schwer',
    ]);
  });

  it('quotes a cell holding the separator or a quote', () => {
    const named = structuredClone(plan);
    named.days[0].title = 'Beine; "schwer"';
    const csv = logsCsv(named, logs, types);
    expect(csv).toContain('2026-11-09;"Beine; ""schwer""";Kraft;');
  });
});
