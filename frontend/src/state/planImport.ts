import type {
  Block,
  BlockKind,
  BlockKindInput,
  BlockKindKey,
  Day,
  Exercise,
  ExerciseGroup,
  ExerciseType,
  Plan,
  ProgressionStep,
  SessionType,
} from '../types';
import {
  BLOCK_KIND_LABEL,
  MAX_EXERCISE_REST_SEC,
  MAX_GROUP_REST_SEC,
  MAX_LEN,
  MAX_STEPS,
  MAX_WARMUP_SETS,
  UNIT,
} from '../data/constants';
import { uid } from '../data/plan';
import { withKind } from './blockKinds';

/**
 * A block as written in the import file: one of the account's own kinds is named by its label,
 * like the activity, since its id means nothing to another account.
 */
export interface ImportedBlock extends Omit<Block, 'kindId'> {
  ownKind?: BlockKindInput;
}

/** A plan day as written in the import file: no id yet, and its activity named rather than numbered. */
export interface ImportedDay {
  short: string;
  title: string;
  /** The activity label from the file; matched against the account's session types by the user. */
  sessionType?: string;
  blocks: ImportedBlock[];
}

export interface ImportedPlan {
  warmup: string[];
  days: ImportedDay[];
}

export type ImportResult = { ok: true; plan: ImportedPlan } | { ok: false; errors: string[] };

// The backend's limits, like MAX_LEN, so a plan that passes here is never rejected by the save.
const MAX_SETS = 99;
const MAX_GROUP_ID = 32;
const COLOR = /^#[0-9a-fA-F]{6}$/;

type Json = Record<string, unknown>;

const isObject = (v: unknown): v is Json =>
  typeof v === 'object' && v !== null && !Array.isArray(v);

/**
 * Reads a plan written in the documented import format and checks every field the app relies on.
 * Keys it does not know (such as a free-text `schedule`) are ignored. All problems are collected,
 * so one round of fixes is enough rather than one per error.
 */
export function parsePlanImport(text: string): ImportResult {
  let data: unknown;
  try {
    data = JSON.parse(text);
  } catch {
    return { ok: false, errors: ['Kein gültiges JSON.'] };
  }
  if (!isObject(data)) return { ok: false, errors: ['Erwartet wird ein Objekt mit "days".'] };

  const errors: string[] = [];

  const str = (v: unknown, where: string, max: number, required = true): string | undefined => {
    if (v === undefined || v === null || v === '') {
      if (required) errors.push(`${where}: fehlt.`);
      return undefined;
    }
    if (typeof v !== 'string') {
      errors.push(`${where}: muss Text sein.`);
      return undefined;
    }
    const trimmed = v.trim();
    if (required && !trimmed) errors.push(`${where}: fehlt.`);
    else if (trimmed.length > max) errors.push(`${where}: höchstens ${max} Zeichen.`);
    return trimmed || undefined;
  };

  /** Text that plans written by hand or by another tool often give as a plain number. */
  const numText = (v: unknown, where: string, max: number, required = true) =>
    str(typeof v === 'number' ? String(v) : v, where, max, required);

  const int = (v: unknown, where: string, max: number): number | undefined => {
    if (typeof v !== 'number' || !Number.isInteger(v) || v < 0 || v > max) {
      errors.push(`${where}: ganze Zahl von 0 bis ${max} erwartet.`);
      return undefined;
    }
    return v;
  };

  const sets = (v: unknown, where: string): number => int(v, where, MAX_SETS) ?? 0;

  const optionalInt = (v: unknown, where: string, max: number) =>
    v === undefined ? undefined : int(v, where, max);

  const step = (raw: unknown, where: string): ProgressionStep | null => {
    if (!isObject(raw)) {
      errors.push(`${where}: muss ein Objekt sein.`);
      return null;
    }
    // Optional like the rep text and a block's name below: the app itself lets them be emptied.
    const name = str(raw.name, `${where} name`, MAX_LEN.stepName, false) ?? '';
    const parsed: ProgressionStep = { name };
    const count = optionalInt(raw.sets, `${where} sets`, MAX_SETS);
    const reps = numText(raw.reps, `${where} reps`, MAX_LEN.reps, false);
    const text = str(raw.text, `${where} text`, MAX_LEN.stepText, false);
    const target = numText(raw.target, `${where} target`, MAX_LEN.stepTarget, false);
    if (count !== undefined) parsed.sets = count;
    if (reps) parsed.reps = reps;
    if (text) parsed.text = text;
    if (target) parsed.target = target;
    return parsed;
  };

  /** An exercise, with the file's name of the group it is in still to be swapped for an id. */
  const exercise = (raw: unknown, where: string): { x: Exercise; group?: string } | null => {
    if (!isObject(raw)) {
      errors.push(`${where}: muss ein Objekt sein.`);
      return null;
    }
    const name = str(raw.name, `${where} name`, MAX_LEN.name) ?? '';
    const label = name ? `${where} („${name}“)` : where;
    const type = raw.type as ExerciseType;
    if (!(typeof type === 'string' && Object.hasOwn(UNIT, type))) {
      errors.push(`${label} type: einer von ${Object.keys(UNIT).join(', ')}.`);
    }
    const reps = numText(raw.reps, `${label} reps`, MAX_LEN.reps, false);
    const note = str(raw.note, `${label} note`, MAX_LEN.note, false);
    const desc = str(raw.desc, `${label} desc`, MAX_LEN.desc, false);
    const warmupSets = optionalInt(raw.warmupSets, `${label} warmupSets`, MAX_WARMUP_SETS);
    const restSec = optionalInt(raw.restSec, `${label} restSec`, MAX_EXERCISE_REST_SEC);
    const group = str(raw.group, `${label} group`, MAX_GROUP_ID, false);

    let steps: ProgressionStep[] | undefined;
    if (raw.steps !== undefined) {
      if (!Array.isArray(raw.steps) || raw.steps.length > MAX_STEPS) {
        errors.push(`${label} steps: Liste von höchstens ${MAX_STEPS} Stufen erwartet.`);
      } else {
        steps = raw.steps
          .map((s, i) => step(s, `${label}, Stufe ${i + 1}`))
          .filter((s): s is ProgressionStep => s !== null);
      }
    }
    let at: number | undefined;
    if (raw.step !== undefined) {
      if (!steps?.length) errors.push(`${label} step: nur zusammen mit steps.`);
      else at = int(raw.step, `${label} step`, steps.length - 1);
    }

    const base = {
      id: uid(),
      name,
      type,
      reps: reps ?? '',
      note,
      desc,
      warmupSets,
      ...(restSec ? { restSec } : {}),
      ...(steps?.length ? { steps } : {}),
      ...(at ? { step: at } : {}),
    };
    if (raw.uni === true) {
      return {
        x: {
          ...base,
          uni: true,
          setsL: sets(raw.setsL, `${label} setsL`),
          setsR: sets(raw.setsR, `${label} setsR`),
        },
        group,
      };
    }
    if (raw.uni !== undefined && raw.uni !== false) errors.push(`${label} uni: true oder false.`);
    return { x: { ...base, uni: false, sets: sets(raw.sets, `${label} sets`) }, group };
  };

  /** The block's own kind, named by label and colour. */
  const ownKind = (raw: unknown, where: string): BlockKindInput | undefined => {
    if (!isObject(raw)) {
      errors.push(`${where}: Objekt mit label und color erwartet.`);
      return undefined;
    }
    const label = str(raw.label, `${where} label`, MAX_LEN.blockKindLabel);
    if (typeof raw.color !== 'string' || !COLOR.test(raw.color)) {
      errors.push(`${where} color: Farbe als #rrggbb erwartet.`);
      return undefined;
    }
    return label ? { label, color: raw.color } : undefined;
  };

  /**
   * The block's supersets and circuits, as the editor would have built them: at least two
   * exercises in a row, none of them an interval, all with the same number of sets.
   */
  const groups = (
    raw: unknown,
    members: { x: Exercise; group?: string }[],
    where: string,
  ): { groups: ExerciseGroup[]; ex: Exercise[] } => {
    const rest = new Map<string, number | undefined>();
    if (raw !== undefined) {
      if (!Array.isArray(raw)) {
        errors.push(`${where} groups: Liste von Gruppen erwartet.`);
      } else {
        raw.forEach((g, i) => {
          const at = `${where}, Gruppe ${i + 1}`;
          if (!isObject(g)) {
            errors.push(`${at}: muss ein Objekt sein.`);
            return;
          }
          const id = str(g.id, `${at} id`, MAX_GROUP_ID);
          if (!id) return;
          if (rest.has(id)) errors.push(`${at} id: „${id}“ kommt doppelt vor.`);
          rest.set(id, optionalInt(g.restSec, `${at} restSec`, MAX_GROUP_REST_SEC));
        });
      }
    }
    for (const m of members) if (m.group && !rest.has(m.group)) rest.set(m.group, undefined);

    const idFor = new Map<string, string>();
    const found: ExerciseGroup[] = [];
    for (const [name, restSec] of rest) {
      const at = `${where}, Gruppe „${name}“`;
      const positions = members.flatMap((m, i) => (m.group === name ? [i] : []));
      const inGroup = positions.map((i) => members[i].x);
      if (positions.length < 2) {
        errors.push(`${at}: braucht mindestens zwei Übungen.`);
        continue;
      }
      if (positions[positions.length - 1] - positions[0] + 1 !== positions.length) {
        errors.push(`${at}: ihre Übungen müssen direkt aufeinander folgen.`);
      }
      if (inGroup.some((x) => x.type === 'interval')) {
        errors.push(`${at}: eine interval-Übung kann nicht in einer Gruppe sein.`);
      }
      if (inGroup.some((x) => x.uni && x.setsL !== x.setsR)) {
        errors.push(`${at}: einseitige Übungen brauchen links und rechts gleich viele Sätze.`);
      }
      if (new Set(inGroup.map((x) => (x.uni ? x.setsL : x.sets))).size > 1) {
        errors.push(`${at}: alle Übungen brauchen gleich viele Sätze.`);
      }
      const id = uid();
      idFor.set(name, id);
      found.push(restSec ? { id, restSec } : { id });
    }
    return {
      groups: found,
      ex: members.map(({ x, group }) => (group ? { ...x, groupId: idFor.get(group) } : x)),
    };
  };

  const block = (raw: unknown, where: string): ImportedBlock | null => {
    if (!isObject(raw)) {
      errors.push(`${where}: muss ein Objekt sein.`);
      return null;
    }
    let kind: BlockKindKey | undefined;
    let own: BlockKindInput | undefined;
    if (raw.ownKind !== undefined) {
      if (raw.kind !== undefined) errors.push(`${where}: kind oder ownKind, nicht beides.`);
      own = ownKind(raw.ownKind, `${where} ownKind`);
    } else {
      kind = raw.kind as BlockKindKey;
      if (!(typeof kind === 'string' && Object.hasOwn(BLOCK_KIND_LABEL, kind))) {
        errors.push(`${where} kind: einer von ${Object.keys(BLOCK_KIND_LABEL).join(', ')}.`);
      }
    }
    const name = str(raw.name, `${where} name`, MAX_LEN.name, false) ?? '';
    if (!Array.isArray(raw.ex)) {
      errors.push(`${where} ex: Liste von Übungen erwartet.`);
      return null;
    }
    const members = raw.ex
      .map((x, i) => exercise(x, `${where}, Übung ${i + 1}`))
      .filter((x): x is { x: Exercise; group?: string } => x !== null);
    const grouped = groups(raw.groups, members, where);
    return {
      ...(own ? { ownKind: own } : { kind }),
      name,
      ex: grouped.ex,
      ...(grouped.groups.length ? { groups: grouped.groups } : {}),
    };
  };

  const day = (raw: unknown, where: string): ImportedDay | null => {
    if (!isObject(raw)) {
      errors.push(`${where}: muss ein Objekt sein.`);
      return null;
    }
    const title = str(raw.title, `${where} title`, MAX_LEN.name) ?? '';
    const label = title ? `${where} („${title}“)` : where;
    const short = str(raw.short, `${label} short`, MAX_LEN.dayShort) ?? '';
    const sessionType = str(raw.sessionType, `${label} sessionType`, MAX_LEN.name, false);
    if (!Array.isArray(raw.blocks)) {
      errors.push(`${label} blocks: Liste von Blöcken erwartet.`);
      return null;
    }
    const blocks = raw.blocks
      .map((b, i) => block(b, `${label}, Block ${i + 1}`))
      .filter((b): b is ImportedBlock => b !== null);
    return { short, title, sessionType, blocks };
  };

  let warmup: string[] = [];
  if (data.warmup !== undefined) {
    if (Array.isArray(data.warmup)) {
      warmup = data.warmup
        .map((w, i) => str(w, `warmup ${i + 1}`, MAX_LEN.warmup))
        .filter((w): w is string => w !== undefined);
    } else {
      errors.push('warmup: Liste von Texten erwartet.');
    }
  }

  let days: ImportedDay[] = [];
  if (Array.isArray(data.days) && data.days.length > 0) {
    days = data.days
      .map((d, i) => day(d, `Tag ${i + 1}`))
      .filter((d): d is ImportedDay => d !== null);
  } else {
    errors.push('days: mindestens ein Tag erwartet.');
  }

  return errors.length ? { ok: false, errors } : { ok: true, plan: { warmup, days } };
}

/** The distinct activity labels the file names, in first-seen order; '' stands for "not given". */
export function importedTypeLabels(plan: ImportedPlan): string[] {
  return [...new Set(plan.days.map((d) => d.sessionType ?? ''))];
}

/** The session type a label names, ignoring case and surrounding space; never a guess beyond that. */
export function matchSessionType(label: string, types: SessionType[]): SessionType | undefined {
  const wanted = label.trim().toLowerCase();
  return wanted ? types.find((t) => t.label.trim().toLowerCase() === wanted) : undefined;
}

/** How an own kind of the file is looked up: its label, ignoring case and surrounding space. */
export const kindLabelKey = (label: string) => label.trim().toLowerCase();

/** The distinct own kinds the file names, in first-seen order, each with its first colour. */
export function importedOwnKinds(plan: ImportedPlan): BlockKindInput[] {
  const found = new Map<string, BlockKindInput>();
  for (const b of plan.days.flatMap((d) => d.blocks)) {
    if (b.ownKind && !found.has(kindLabelKey(b.ownKind.label))) {
      found.set(kindLabelKey(b.ownKind.label), b.ownKind);
    }
  }
  return [...found.values()];
}

/** The account's kind, shared or own, that a label of the file names. */
export function matchBlockKind(label: string, kinds: BlockKind[]): BlockKind | undefined {
  return kinds.find((k) => kindLabelKey(k.label) === kindLabelKey(label));
}

/**
 * The imported days as plan days, each bound to the session type chosen for its label and each
 * own kind's block to the account's kind of that label. `typeFor` has to cover every label of
 * {@link importedTypeLabels}, `kindFor` every {@link kindLabelKey} of {@link importedOwnKinds}.
 */
export function toDays(
  imported: ImportedPlan,
  typeFor: Map<string, string>,
  kindFor: Map<string, BlockKind>,
): Day[] {
  return imported.days.map(({ sessionType, blocks, ...d }) => ({
    ...d,
    id: uid(),
    sessionTypeId: typeFor.get(sessionType ?? '')!,
    blocks: blocks.map(({ ownKind, ...b }) =>
      ownKind ? withKind(b, kindFor.get(kindLabelKey(ownKind.label))!) : b,
    ),
  }));
}

/**
 * Appends the days to the plan. The warmup list is shared by every day, so only items not already
 * on it are added.
 */
export function mergeImport(plan: Plan, days: Day[], warmup: string[]): Plan {
  const known = new Set(plan.warmup.map((w) => w.trim().toLowerCase()));
  const merged = [...plan.warmup];
  for (const item of warmup) {
    const key = item.toLowerCase();
    if (known.has(key)) continue;
    known.add(key);
    merged.push(item);
  }
  return { warmup: merged, days: [...plan.days, ...days] };
}
