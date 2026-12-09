import type { Block, BlockKind, Exercise, Plan, SessionType, WorkoutLog } from '../types';
import { EFFORT_LABEL, SET_KIND, UNIT } from '../data/constants';
import { blockKindOf } from './blockKinds';
import { blockSegments } from './planOps';
import { historyEntries } from './history';

type Json = Record<string, unknown>;

/** Leaves out what is unset or empty, as the import format asks for optional fields. */
function compact(fields: Json): Json {
  return Object.fromEntries(
    Object.entries(fields).filter(([, v]) => v !== undefined && v !== '' && v !== 0),
  );
}

function exerciseJson(x: Exercise, group: string | undefined): Json {
  return {
    name: x.name,
    type: x.type,
    ...(x.uni ? { uni: true, setsL: x.setsL, setsR: x.setsR } : { sets: x.sets }),
    reps: x.reps,
    ...compact({ note: x.note, desc: x.desc, warmupSets: x.warmupSets, restSec: x.restSec }),
    ...(x.steps?.length
      ? {
          steps: x.steps.map((s) => ({
            name: s.name,
            ...compact({ reps: s.reps, text: s.text, target: s.target }),
            // 0 sets is a real step setting, unlike the other fields' empty text.
            ...(s.sets !== undefined ? { sets: s.sets } : {}),
          })),
        }
      : {}),
    ...compact({ step: x.steps?.length ? x.step : undefined, group }),
  };
}

/**
 * A block with its groups named 1, 2, … in order: the app's group ids are random and mean nothing
 * in a file. Only groups with members are written, as the editor never leaves others behind.
 */
function blockJson(b: Block, kinds: BlockKind[]): Json {
  const kind = blockKindOf(b, kinds);
  const groupName = new Map<string, string>();
  const groups: Json[] = [];
  for (const { group } of blockSegments(b)) {
    if (!group || groupName.has(group.id)) continue;
    const name = String(groups.length + 1);
    groupName.set(group.id, name);
    groups.push(compact({ id: name, restSec: group.restSec }));
  }
  return {
    ...(kind && !kind.key
      ? { ownKind: { label: kind.label, color: kind.color } }
      : { kind: kind?.key ?? b.kind }),
    name: b.name,
    ...(groups.length ? { groups } : {}),
    ex: b.ex.map((x) => exerciseJson(x, x.groupId && groupName.get(x.groupId))),
  };
}

/**
 * The plans in the import format (`public/plan-import.md`), so the file imports again, here or in
 * another account. Photos and interval timers stay behind: both belong to this account.
 */
export function plansJson(plan: Plan, types: SessionType[], kinds: BlockKind[]): string {
  const typeLabel = new Map(types.map((t) => [t.id, t.label]));
  const data = {
    ...(plan.warmup.length ? { warmup: plan.warmup } : {}),
    days: plan.days.map((d) => ({
      short: d.short,
      title: d.title,
      ...compact({ sessionType: typeLabel.get(d.sessionTypeId) }),
      blocks: d.blocks.map((b) => blockJson(b, kinds)),
    })),
  };
  return JSON.stringify(data, null, 2);
}

/**
 * Every logged workout, oldest first, with names rather than ids: the ids only mean something to
 * this account's plans, so the file is for reading and keeping, not for importing again. `set`
 * counts from 1 within its side and kind, as the app shows it.
 */
export function logsJson(plan: Plan, logs: WorkoutLog[], types: SessionType[]): string {
  const typeLabel = new Map(types.map((t) => [t.id, t.label]));
  const workouts = historyEntries(plan, logs)
    .reverse()
    .map((e) => ({
      date: e.date,
      plan: e.day?.title ?? null,
      activity: (e.day && typeLabel.get(e.day.sessionTypeId)) ?? null,
      exercises: e.exercises.map(({ exercise, lines, rating }) => ({
        name: exercise.name,
        type: exercise.type,
        ...(rating ? { effort: rating.effort, ...compact({ step: rating.step }) } : {}),
        sets: lines.flatMap(({ side, kind, sets }) =>
          sets.map((s) => ({
            side,
            kind,
            set: s.index + 1,
            value: s.value,
            ...compact({ reps: s.reps }),
          })),
        ),
      })),
    }));
  return JSON.stringify({ workouts }, null, 2);
}

const SIDE_TEXT = { B: 'beidseitig', L: 'links', R: 'rechts' } as const;
const KIND_TEXT = { [SET_KIND.work]: 'Arbeitssatz', [SET_KIND.warmup]: 'Aufwärmsatz' } as const;

const CSV_HEADER = [
  'Datum',
  'Plan',
  'Aktivität',
  'Übung',
  'Einheit',
  'Seite',
  'Art',
  'Satz',
  'Wert',
  'Wdh',
  'Gefühl',
];

/**
 * One cell. Text a spreadsheet would run as a formula (`=`, `+`, `-`, `@` up front) gets a `'`
 * first, unless it is a plain number such as a negative value.
 */
function cell(value: string): string {
  const safe =
    /^[=+\-@\t\r]/.test(value) && !/^[+-]?\d+([.,]\d+)?$/.test(value) ? `'${value}` : value;
  return /[";\n\r]/.test(safe) ? `"${safe.replace(/"/g, '""')}"` : safe;
}

/**
 * Every logged set as one row, oldest workout first. Semicolons and a byte-order mark, as German
 * Excel expects them to open the file straight into columns with its umlauts intact. An exercise
 * that was only rated gets one row without a set.
 */
export function logsCsv(plan: Plan, logs: WorkoutLog[], types: SessionType[]): string {
  const typeLabel = new Map(types.map((t) => [t.id, t.label]));
  const rows = [CSV_HEADER];
  for (const e of historyEntries(plan, logs).reverse()) {
    const head = [e.date, e.day?.title ?? '', (e.day && typeLabel.get(e.day.sessionTypeId)) ?? ''];
    for (const { exercise, lines, rating } of e.exercises) {
      const ex = [exercise.name, UNIT[exercise.type]];
      const effort = rating ? EFFORT_LABEL[rating.effort] : '';
      if (!lines.length) rows.push([...head, ...ex, '', '', '', '', '', effort]);
      for (const { side, kind, sets } of lines) {
        for (const s of sets) {
          rows.push([
            ...head,
            ...ex,
            SIDE_TEXT[side],
            KIND_TEXT[kind],
            String(s.index + 1),
            s.value,
            s.reps,
            effort,
          ]);
        }
      }
    }
  }
  return '﻿' + rows.map((r) => r.map(cell).join(';')).join('\r\n') + '\r\n';
}
