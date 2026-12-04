import { describe, expect, it } from 'vitest';
import type { Exercise, SessionValues, WorkoutLog } from '../types';
import * as logOps from './logOps';

function log(date: string, dayId: string, vals: Record<string, SessionValues> = {}): WorkoutLog {
  return { date, dayId, vals, warm: [] };
}

describe('finding a log', () => {
  it('matches on date and plan together, not either alone', () => {
    const logs = [log('2026-08-20', 'mo'), log('2026-08-20', 'di')];
    expect(logOps.findLog(logs, '2026-08-20', 'di')).toBe(logs[1]);
    expect(logOps.findLog(logs, '2026-08-21', 'di')).toBeUndefined();
    expect(logOps.findLog(logs, '2026-08-20', 'fr')).toBeUndefined();
  });
});

describe('reading a value', () => {
  it('returns an empty string for every kind of miss', () => {
    const entry = log('2026-08-20', 'mo', { squat: { B: ['60'] } });
    expect(logOps.getVal(entry, 'squat', 'B', 0)).toBe('60');
    expect(logOps.getVal(entry, 'squat', 'B', 5)).toBe('');
    expect(logOps.getVal(entry, 'squat', 'L', 0)).toBe('');
    expect(logOps.getVal(entry, 'bench', 'B', 0)).toBe('');
    expect(logOps.getVal(undefined, 'squat', 'B', 0)).toBe('');
  });
});

describe('writing a value', () => {
  it('starts a log for a day that has none yet', () => {
    const next = logOps.setVal([], '2026-08-20', 'mo', 'squat', 'B', 0, '60');
    expect(next).toHaveLength(1);
    expect(next[0]).toEqual({
      date: '2026-08-20',
      dayId: 'mo',
      vals: { squat: { B: ['60'] } },
      warm: [],
    });
  });

  it('updates the matching log and leaves the others alone', () => {
    const other = log('2026-08-19', 'mo', { squat: { B: ['50'] } });
    const logs = [other, log('2026-08-20', 'mo', { squat: { B: ['60'] } })];

    const next = logOps.setVal(logs, '2026-08-20', 'mo', 'squat', 'B', 0, '65');

    expect(next).toHaveLength(2);
    expect(next[0]).toBe(other);
    expect(next[1].vals.squat.B).toEqual(['65']);
  });

  it('keeps the other sides and exercises of the same log', () => {
    const logs = [log('2026-08-20', 'mo', { squat: { B: ['60'] }, row: { L: ['20'] } })];

    const next = logOps.setVal(logs, '2026-08-20', 'mo', 'row', 'R', 0, '22');

    expect(next[0].vals.squat.B).toEqual(['60']);
    expect(next[0].vals.row).toEqual({ L: ['20'], R: ['22'] });
  });

  it('leaves a gap when a later set is filled first', () => {
    const next = logOps.setVal([], '2026-08-20', 'mo', 'squat', 'B', 2, '60');
    expect(next[0].vals.squat.B).toEqual([undefined, undefined, '60']);
  });

  it('does not mutate the array or the log it was given', () => {
    const logs = [log('2026-08-20', 'mo', { squat: { B: ['60'] } })];
    const snapshot = structuredClone(logs);

    logOps.setVal(logs, '2026-08-20', 'mo', 'squat', 'B', 0, '65');
    logOps.toggleWarmup(logs, '2026-08-20', 'mo', 0);

    expect(logs).toEqual(snapshot);
  });
});

describe('warmup checkboxes', () => {
  it('toggles a position on and off, starting a log if needed', () => {
    let logs = logOps.toggleWarmup([], '2026-08-20', 'mo', 1);
    expect(logs[0].warm).toEqual([undefined, true]);

    logs = logOps.toggleWarmup(logs, '2026-08-20', 'mo', 1);
    expect(logs[0].warm[1]).toBe(false);
  });
});

describe('previous values', () => {
  const logs = [
    log('2026-08-10', 'mo', { squat: { B: ['50', '50'] } }),
    log('2026-08-17', 'mo', { squat: { B: ['55', ''] } }),
    log('2026-08-24', 'mo', { squat: { B: ['60', '60'] } }),
  ];

  it('takes the most recent entry strictly before the given date', () => {
    const previous = logOps.lastSets(logs, '2026-08-24');
    expect(previous.get(logOps.positionKey('squat', 'B', 0))?.value).toBe('55');
  });

  it('skips blanks and falls back to the newest workout that has a value', () => {
    const previous = logOps.lastSets(logs, '2026-08-24');
    expect(previous.get(logOps.positionKey('squat', 'B', 1))?.value).toBe('50');
  });

  it('is empty when nothing precedes the date', () => {
    expect(logOps.lastSets(logs, '2026-08-01').size).toBe(0);
  });

  it('looks across plans, since an exercise can appear on more than one', () => {
    const across = [
      log('2026-08-10', 'mo', { squat: { B: ['50'] } }),
      log('2026-08-12', 'di', { squat: { B: ['52'] } }),
    ];
    const previous = logOps.lastSets(across, '2026-08-20');
    expect(previous.get(logOps.positionKey('squat', 'B', 0))?.value).toBe('52');
  });

  it('keeps sides apart', () => {
    const sided = [log('2026-08-10', 'mo', { row: { L: ['20'], R: ['24'] } })];
    const previous = logOps.lastSets(sided, '2026-08-20');
    expect(previous.get(logOps.positionKey('row', 'L', 0))?.value).toBe('20');
    expect(previous.get(logOps.positionKey('row', 'R', 0))?.value).toBe('24');
  });
});

describe('reps', () => {
  it('stores reps next to the value, and drops them when the value is cleared', () => {
    let logs = logOps.setVal([], '2026-08-20', 'mo', 'squat', 'B', 1, '60', '8');
    expect(logOps.getReps(logs[0], 'squat', 'B', 1)).toBe('8');

    logs = logOps.setVal(logs, '2026-08-20', 'mo', 'squat', 'B', 1, '', '8');
    expect(logOps.getReps(logs[0], 'squat', 'B', 1)).toBe('');
  });

  it('adds no reps field to a log that never had reps', () => {
    const logs = logOps.setVal([], '2026-08-20', 'mo', 'squat', 'B', 0, '60');
    expect(logs[0]).not.toHaveProperty('reps');
  });

  it('pairs the previous value with the reps of that same workout', () => {
    const logs = [
      { ...log('2026-08-10', 'mo', { squat: { B: ['50'] } }), reps: { squat: { B: ['10'] } } },
      log('2026-08-17', 'mo', { squat: { B: ['55'] } }),
    ];
    const previous = logOps.lastSets(logs, '2026-08-24');
    expect(previous.get(logOps.positionKey('squat', 'B', 0))).toEqual({ value: '55', reps: '' });
  });
});

describe('what an entry starts with', () => {
  const none = { value: '', reps: '' };
  const sources = (over: Partial<logOps.EntrySources>): logOps.EntrySources => ({
    current: none,
    last: none,
    previous: none,
    step: undefined,
    planReps: '',
    ...over,
  });

  it('shows an entered set as it is', () => {
    const current = { value: '60', reps: '' };
    const step = { name: 'W2', reps: '10', target: '70' };
    expect(logOps.entryDefaults(sources({ current, step, planReps: '10' }))).toEqual(current);
  });

  it("takes the step's value and reps over last time", () => {
    const step = { name: 'W2', reps: '10', target: '42.5' };
    const last = { value: '40', reps: '8' };
    expect(logOps.entryDefaults(sources({ last, step, planReps: '10' }))).toEqual({
      value: '42.5',
      reps: '10',
    });
  });

  it('falls back to last time for what the step leaves open', () => {
    const step = { name: 'W2', sets: 4 };
    const last = { value: '40', reps: '8' };
    expect(logOps.entryDefaults(sources({ last, step, planReps: '6' }))).toEqual(last);
  });

  it("keeps a logged count inside the step's range, and leaves one outside it to the chips", () => {
    const step = { name: 'W3', reps: '8-10' };
    const within = { value: '40', reps: '9' };
    expect(logOps.entryDefaults(sources({ last: within, step, planReps: '8-10' }))).toEqual(within);
    const below = { value: '40', reps: '6' };
    expect(logOps.entryDefaults(sources({ last: below, step, planReps: '8-10' }))).toEqual({
      value: '40',
      reps: '',
    });
  });

  it('uses last time without a progression, and the plan count only without any logged reps', () => {
    const last = { value: '40', reps: '7' };
    expect(logOps.entryDefaults(sources({ last, planReps: '8' }))).toEqual(last);
    expect(
      logOps.entryDefaults(sources({ last: { value: '40', reps: '' }, planReps: '8' })),
    ).toEqual({ value: '40', reps: '8' });
  });

  it('copies the set just done when this one has no history', () => {
    const previous = { value: '45', reps: '6' };
    expect(logOps.entryDefaults(sources({ previous, planReps: '6-8' }))).toEqual(previous);
    expect(logOps.entryDefaults(sources({ last: { value: '40', reps: '8' }, previous }))).toEqual({
      value: '40',
      reps: '8',
    });
  });

  it('starts empty with nothing to go on', () => {
    expect(logOps.entryDefaults(sources({ planReps: 'max' }))).toEqual(none);
  });
});

describe('what the save accepts of an entry', () => {
  it('takes a value without reps, and whole rep counts from 1 to 999', () => {
    expect(logOps.entryProblem({ value: '40', reps: '' })).toBeNull();
    expect(logOps.entryProblem({ value: '40', reps: '1' })).toBeNull();
    expect(logOps.entryProblem({ value: '40', reps: '999' })).toBeNull();
  });

  it('refuses reps the save would refuse', () => {
    for (const reps of ['0', '1000', '2.5', '1e2', '-3', '08x']) {
      expect(logOps.entryProblem({ value: '40', reps })).toMatch(/Wiederholungen/);
    }
  });

  it('refuses a value longer than the save keeps', () => {
    expect(logOps.entryProblem({ value: 'x'.repeat(64), reps: '' })).toBeNull();
    expect(logOps.entryProblem({ value: 'x'.repeat(65), reps: '' })).toMatch(/64 Zeichen/);
  });
});

describe('the first entry of a workout', () => {
  it('is the first non-empty value, ignoring warm-up ticks and cleared sets', () => {
    expect(logOps.startsWorkout(undefined, '60')).toBe(true);
    expect(logOps.startsWorkout({ ...log('2026-08-20', 'mo'), warm: [true] }, '60')).toBe(true);
    expect(logOps.startsWorkout(log('2026-08-20', 'mo', { squat: { B: ['', ''] } }), '60')).toBe(
      true,
    );
  });

  it('is not an empty value, nor anything after a set is already logged', () => {
    expect(logOps.startsWorkout(undefined, '')).toBe(false);
    expect(logOps.startsWorkout(log('2026-08-20', 'mo', { squat: { L: ['8'] } }), '60')).toBe(
      false,
    );
  });
});

describe('the end of a round of a group', () => {
  const press: Exercise = {
    id: 'press',
    name: 'Press',
    type: 'kg',
    uni: false,
    sets: 3,
    reps: '8',
  };
  const row: Exercise = {
    id: 'row',
    name: 'Row',
    type: 'kg',
    uni: true,
    setsL: 3,
    setsR: 3,
    reps: '8',
  };
  const members = [press, row];

  it('comes with the last missing set of the round, in whatever order they were entered', () => {
    const l = log('2026-08-20', 'mo', { press: { B: ['60'] }, row: { L: ['20'] } });
    expect(logOps.finishesRound(l, members, 'row', 'R', 0, '20')).toBe(true);

    const rowFirst = log('2026-08-20', 'mo', { row: { L: ['20'], R: ['20'] } });
    expect(logOps.finishesRound(rowFirst, members, 'press', 'B', 0, '60')).toBe(true);
  });

  it('does not come while a member still misses the set, nor after the last round', () => {
    const l = log('2026-08-20', 'mo', { press: { B: ['60'] } });
    expect(logOps.finishesRound(l, members, 'row', 'L', 0, '20')).toBe(false);

    const last = log('2026-08-20', 'mo', {
      press: { B: ['', '', '60'] },
      row: { L: ['', '', '20'] },
    });
    expect(logOps.finishesRound(last, members, 'row', 'R', 2, '20')).toBe(false);
  });

  it('does not come again when a set of a finished round is changed or cleared', () => {
    const l = log('2026-08-20', 'mo', { press: { B: ['60'] }, row: { L: ['20'], R: ['20'] } });
    expect(logOps.finishesRound(l, members, 'press', 'B', 0, '62')).toBe(false);
    expect(logOps.finishesRound(l, members, 'press', 'B', 0, '')).toBe(false);
  });

  it('comes after each set but the last for an exercise on its own', () => {
    const empty = log('2026-08-20', 'mo');
    expect(logOps.finishesRound(empty, [press], 'press', 'B', 0, '60')).toBe(true);

    const last = log('2026-08-20', 'mo', { press: { B: ['60', '60'] } });
    expect(logOps.finishesRound(last, [press], 'press', 'B', 2, '60')).toBe(false);
  });

  it('waits for both sides of a left/right exercise on its own', () => {
    const empty = log('2026-08-20', 'mo');
    expect(logOps.finishesRound(empty, [row], 'row', 'L', 0, '20')).toBe(false);

    const leftDone = log('2026-08-20', 'mo', { row: { L: ['20'] } });
    expect(logOps.finishesRound(leftDone, [row], 'row', 'R', 0, '20')).toBe(true);
  });
});

describe('warm-up sets', () => {
  it('are numbered apart from the working sets and never touch them', () => {
    let logs = logOps.setVal([], '2026-08-20', 'mo', 'squat', 'B', 0, '80', '5');
    logs = logOps.setVal(logs, '2026-08-20', 'mo', 'squat', 'B', 0, '40', '8', 'warmup');

    expect(logs[0].vals).toEqual({ squat: { B: ['80'] } });
    expect(logs[0].reps).toEqual({ squat: { B: ['5'] } });
    expect(logs[0].warmupVals).toEqual({ squat: { B: ['40'] } });
    expect(logs[0].warmupReps).toEqual({ squat: { B: ['8'] } });
    expect(logOps.getVal(logs[0], 'squat', 'B', 0, 'warmup')).toBe('40');
    expect(logOps.getReps(logs[0], 'squat', 'B', 0, 'warmup')).toBe('8');
    expect(logOps.getVal(logs[0], 'squat', 'B', 0)).toBe('80');
  });

  it('keeps the field once cleared, so the save says they are gone', () => {
    let logs = logOps.setVal([], '2026-08-20', 'mo', 'squat', 'B', 0, '40', '', 'warmup');
    logs = logOps.setVal(logs, '2026-08-20', 'mo', 'squat', 'B', 0, '', '', 'warmup');
    expect(logs[0].warmupVals).toEqual({ squat: { B: [''] } });
  });

  it('start the workout like a working set does', () => {
    const warmedUp = { ...log('2026-08-20', 'mo'), warmupVals: { squat: { B: ['40'] } } };
    expect(logOps.hasValues(warmedUp)).toBe(true);
    expect(logOps.startsWorkout(warmedUp, '80')).toBe(false);
  });

  it('remember last time per warm-up position, never mixing it with the working sets', () => {
    const earlier: WorkoutLog = {
      ...log('2026-08-13', 'mo', { squat: { B: ['80'] } }),
      warmupVals: { squat: { B: ['40', '60'] } },
      warmupReps: { squat: { B: ['8', '5'] } },
    };
    const last = logOps.lastSets([earlier], '2026-08-20');

    expect(last.get(logOps.positionKey('squat', 'B', 0))).toEqual({ value: '80', reps: '' });
    expect(last.get(logOps.positionKey('squat', 'B', 0, 'warmup'))).toEqual({
      value: '40',
      reps: '8',
    });
    expect(last.get(logOps.positionKey('squat', 'B', 1, 'warmup'))?.value).toBe('60');
    expect(last.get(logOps.positionKey('squat', 'B', 1))).toBeUndefined();
  });
});

describe('ratings', () => {
  it('rates an exercise, starting the log if needed, and removes the rating again', () => {
    let logs: WorkoutLog[] = [];
    logs = logOps.setRating(logs, '2026-11-20', 'mo', 'row', { effort: 'mittel', step: 'W2' });
    expect(logOps.getRating(logs[0], 'row')).toEqual({ effort: 'mittel', step: 'W2' });

    logs = logOps.setRating(logs, '2026-11-20', 'mo', 'row', null);
    expect(logOps.getRating(logs[0], 'row')).toBeUndefined();
    // Kept as {} so the backend can tell a removal from a client that knows nothing of ratings.
    expect(logs[0].ratings).toEqual({});
  });

  it('a rating alone does not count as the workout being done', () => {
    const logs = logOps.setRating([], '2026-11-20', 'mo', 'row', { effort: 'leicht' });
    expect(logOps.hasValues(logs[0])).toBe(false);
  });
});
