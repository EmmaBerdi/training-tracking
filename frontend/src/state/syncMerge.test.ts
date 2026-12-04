import { describe, expect, it } from 'vitest';
import type { AppState, Day, SessionValues, WorkoutLog } from '../types';
import { mergeOfflineEdits } from './syncMerge';

function log(date: string, dayId: string, vals: Record<string, SessionValues> = {}): WorkoutLog {
  return { date, dayId, vals, warm: [] };
}

function day(id: string, title = id): Day {
  return { id, short: id.toUpperCase(), title, sessionTypeId: 'kraft', blocks: [] };
}

function state(logs: WorkoutLog[], days: Day[] = [], warmup: string[] = []): AppState {
  return { plan: { warmup, days }, logs };
}

describe('merging offline edits into a newer server state', () => {
  it('keeps workouts logged offline and those another device saved meanwhile', () => {
    const base = state([log('2026-08-18', 'mo', { squat: { B: ['60'] } })]);
    const local = state([...base.logs, log('2026-08-20', 'mo', { squat: { B: ['62'] } })]);
    const remote = state([...base.logs, log('2026-08-19', 'di', { bench: { B: ['40'] } })]);

    expect(mergeOfflineEdits(base, local, remote).logs).toEqual([
      base.logs[0],
      remote.logs[1],
      local.logs[1],
    ]);
  });

  it("takes the device's version of a workout it changed, in the server's order", () => {
    const base = state([log('2026-08-18', 'mo'), log('2026-08-20', 'mo')]);
    const edited = log('2026-08-18', 'mo', { squat: { B: ['60'] } });
    const local = state([edited, base.logs[1]]);
    const remote = state([base.logs[1], log('2026-08-18', 'mo', { squat: { B: ['55'] } })]);

    expect(mergeOfflineEdits(base, local, remote).logs).toEqual([base.logs[1], edited]);
  });

  it("takes the server's version of a workout the device left alone", () => {
    const base = state([log('2026-08-18', 'mo')]);
    const remote = state([log('2026-08-18', 'mo', { squat: { B: ['60'] } })]);

    expect(mergeOfflineEdits(base, base, remote)).toEqual(remote);
  });

  it('counts a workout changed only in its warm-up sets as changed', () => {
    const base = state([log('2026-08-18', 'mo', { squat: { B: ['80'] } })]);
    const edited = { ...base.logs[0], warmupVals: { squat: { B: ['40'] } } };
    const remote = state([log('2026-08-18', 'mo', { squat: { B: ['82'] } })]);

    expect(mergeOfflineEdits(base, state([edited]), remote).logs).toEqual([edited]);
  });

  it('drops a workout the device removed', () => {
    const base = state([log('2026-08-18', 'mo'), log('2026-08-20', 'mo')]);
    const local = state([base.logs[1]]);
    const remote = state([...base.logs, log('2026-08-21', 'di')]);

    expect(mergeOfflineEdits(base, local, remote).logs).toEqual([base.logs[1], remote.logs[2]]);
  });

  it('treats a field spelled out as undefined like a missing one', () => {
    const base = state([log('2026-08-18', 'mo')]);
    const local = state([{ ...base.logs[0], reps: undefined }]);
    const remote = state([log('2026-08-18', 'mo', { squat: { B: ['60'] } })]);

    expect(mergeOfflineEdits(base, local, remote).logs).toEqual(remote.logs);
  });

  it('merges plans one by one, like workouts', () => {
    const base = state([], [day('mo'), day('di')]);
    const local = state([], [day('mo', 'Beine neu'), day('di')]);
    const remote = state([], [day('mo'), day('di', 'Push neu'), day('fr')]);

    expect(mergeOfflineEdits(base, local, remote).plan.days).toEqual([
      day('mo', 'Beine neu'),
      day('di', 'Push neu'),
      day('fr'),
    ]);
  });

  it('keeps the warm-up of whichever side changed it', () => {
    const base = state([], [], ['Hüfte']);
    const remote = state([], [], ['Hüfte', 'Schulter']);

    expect(mergeOfflineEdits(base, base, remote).plan.warmup).toEqual(['Hüfte', 'Schulter']);
    expect(mergeOfflineEdits(base, state([], [], ['Knie']), remote).plan.warmup).toEqual(['Knie']);
  });
});
