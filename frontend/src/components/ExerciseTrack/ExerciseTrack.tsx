import type { ExerciseType, SetKind, Side } from '../../types';
import { SET_KIND, UNIT } from '../../data/constants';
import { TOUR_TARGET } from '../Tour/targets';
import styles from './ExerciseTrack.module.scss';

interface ExerciseTrackProps {
  exId: string;
  name: string;
  type: ExerciseType;
  side: Side;
  count: number;
  /** Warm-up sets, shown ahead of the working sets. */
  warmupCount: number;
  getVal: (exId: string, side: Side, i: number, kind: SetKind) => string;
  lastVal: (exId: string, side: Side, i: number, kind: SetKind) => string;
  getReps: (exId: string, side: Side, i: number, kind: SetKind) => string;
  lastReps: (exId: string, side: Side, i: number, kind: SetKind) => string;
  isRecord: (exId: string, side: Side, i: number, type: ExerciseType) => boolean;
  onOpenEntry: (
    exId: string,
    side: Side,
    i: number,
    name: string,
    type: ExerciseType,
    kind: SetKind,
  ) => void;
}

const SIDE_LABEL: Record<Side, string> = { B: '', L: 'L', R: 'R' };

/** What an empty chip calls its set when nothing was logged there before. */
const SET_NAME: Record<SetKind, string> = { work: 'Satz', warmup: 'Aufw.' };

/**
 * The small line under a chip's number. Logged reps take the unit's place: the exercise heading
 * already names the unit. An empty chip says whose number it shows, or which set it is.
 */
function chipCaption(
  current: string,
  last: string,
  reps: string,
  type: ExerciseType,
  kind: SetKind,
  i: number,
) {
  if (current) return reps ? `× ${reps}` : UNIT[type];
  if (last) return reps ? `zuletzt × ${reps}` : 'zuletzt';
  return `${SET_NAME[kind]} ${i + 1}`;
}

export function ExerciseTrack({
  exId,
  name,
  type,
  side,
  count,
  warmupCount,
  getVal,
  lastVal,
  getReps,
  lastReps,
  isRecord,
  onOpenEntry,
}: ExerciseTrackProps) {
  const chip = (kind: SetKind, i: number) => {
    const current = getVal(exId, side, i, kind);
    const last = lastVal(exId, side, i, kind);
    const reps = current ? getReps(exId, side, i, kind) : lastReps(exId, side, i, kind);
    // An empty chip shows the last number logged at this position as a target, greyed out.
    const shown = current || last || '·';
    const warmup = kind === SET_KIND.warmup;
    const record = !warmup && current !== '' && isRecord(exId, side, i, type);
    return (
      <button
        key={`${kind}-${i}`}
        type="button"
        className={`${styles.chip} ${current ? styles.chipFilled : styles.chipEmpty} ${
          warmup ? styles.chipWarmup : ''
        } ${record ? styles.chipRecord : ''}`}
        aria-label={warmup ? `Aufwärmsatz ${i + 1}: ${shown}` : undefined}
        onClick={() => onOpenEntry(exId, side, i, name, type, kind)}
      >
        {record && (
          <span className={styles.recordBadge} title="Persönlicher Rekord">
            PR
          </span>
        )}
        <span className={styles.chipValue}>{shown}</span>
        <span className={styles.chipUnit}>{chipCaption(current, last, reps, type, kind, i)}</span>
      </button>
    );
  };

  return (
    <div className={styles.track}>
      <span className={`${styles.side} ${side === 'R' ? styles.sideRight : ''}`}>
        {SIDE_LABEL[side]}
      </span>
      <div className={styles.chips} data-tour={TOUR_TARGET.sets}>
        {Array.from({ length: warmupCount }, (_, i) => chip(SET_KIND.warmup, i))}
        {Array.from({ length: count }, (_, i) => chip(SET_KIND.work, i))}
      </div>
    </div>
  );
}
