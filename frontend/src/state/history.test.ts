import { describe, expect, it } from 'vitest';
import type { Exercise, Plan, WorkoutLog } from '../types';
import { historyEntries } from './history';

const squat: Exercise = {
  id: 'squat',
  name: 'Kniebeuge',
  type: 'kg',
  reps: '5',
  uni: false,
  sets: 3,
};
const lunge: Exercise = {
  id: 'lunge',
  name: 'Ausfallschritt',
  type: 'bw',
  reps: '8',
  uni: true,
  setsL: 2,
  setsR: 2,
};
const intervals: Exercise = {
  id: 'hiit',
  name: 'Intervalle',
  type: 'interval',
  reps: '1',
  uni: false,
  sets: 4,
};

const plan: Plan = {
  warmup: [],
  days: [
    {
      id: 'a',
      short: 'A',
      title: 'Beine',
      sessionTypeId: 'kraft',
      blocks: [{ kind: 'kraft', name: 'Haupt', ex: [lunge, squat, intervals] }],
    },
  ],
};

function log(date: string, dayId: string, rest: Partial<WorkoutLog> = {}): WorkoutLog {
  return { date, dayId, vals: {}, warm: [], ...rest };
}

describe('history', () => {
  it('lists logged workouts newest first and leaves out ones with nothing entered', () => {
    const entries = historyEntries(plan, [
      log('2026-11-02', 'a', { vals: { squat: { B: ['60'] } } }),
      log('2026-11-09', 'a', { warm: [true] }),
      log('2026-11-16', 'a', { vals: { squat: { B: ['65'] } } }),
    ]);

    expect(entries.map((e) => e.date)).toEqual(['2026-11-16', '2026-11-02']);
  });

  it('keeps the plan order and shows warm-up sets ahead of working sets per side', () => {
    const [entry] = historyEntries(plan, [
      log('2026-11-02', 'a', {
        vals: { squat: { B: ['60', '', '62.5'] }, lunge: { L: ['8'], R: ['7'] } },
        reps: { squat: { B: ['5', '', '4'] } },
        warmupVals: { squat: { B: ['40'] } },
      }),
    ]);

    expect(entry.day?.title).toBe('Beine');
    expect(entry.exercises.map((x) => [x.exercise.id, x.lines])).toEqual([
      [
        'lunge',
        [
          { side: 'L', kind: 'work', sets: [{ index: 0, value: '8', reps: '' }] },
          { side: 'R', kind: 'work', sets: [{ index: 0, value: '7', reps: '' }] },
        ],
      ],
      [
        'squat',
        [
          { side: 'B', kind: 'warmup', sets: [{ index: 0, value: '40', reps: '' }] },
          {
            side: 'B',
            kind: 'work',
            sets: [
              { index: 0, value: '60', reps: '5' },
              { index: 2, value: '62.5', reps: '4' },
            ],
          },
        ],
      ],
    ]);
  });

  it('lists a workout that was only rated, with the effort on its exercise', () => {
    const [entry] = historyEntries(plan, [
      log('2026-11-02', 'a', { ratings: { hiit: { effort: 'schwer', step: 'W2' } } }),
    ]);

    expect(entry.exercises).toEqual([
      { exercise: intervals, lines: [], rating: { effort: 'schwer', step: 'W2' } },
    ]);
  });

  it('keeps a workout whose plan was deleted, without naming any exercise', () => {
    const [entry] = historyEntries(plan, [
      log('2026-11-02', 'gone', { vals: { squat: { B: ['60'] } } }),
    ]);

    expect(entry.day).toBeUndefined();
    expect(entry.exercises).toEqual([]);
  });
});
