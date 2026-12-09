import { Fragment } from 'react';
import type {
  Block,
  BlockKind,
  BlockRef,
  Exercise,
  ExerciseGroup,
  ExerciseType,
  SetKind,
  Side,
} from '../../types';
import { BLOCK_KIND_LABEL, MAX_GROUP_REST_SEC, MAX_LEN } from '../../data/constants';
import { blockSegments, canLinkWithNext, exerciseTracks } from '../../state/planOps';
import { formatClock } from '../../state/timerOps';
import { blockAccent } from '../../utils/cssVar';
import { ExerciseCard } from '../ExerciseCard/ExerciseCard';
import { ExerciseEditor } from '../ExerciseEditor/ExerciseEditor';
import { NumberInput } from '../NumberInput/NumberInput';
import type { BlockActions, ExerciseActions, ProgressActions, TimerActions } from '../actions';
import styles from './BlockSection.module.scss';

interface BlockSectionProps {
  block: Block;
  /** Undefined until the kinds have loaded. */
  kind: BlockKind | undefined;
  blockRef: BlockRef;
  isFirst: boolean;
  isLast: boolean;
  editing: boolean;
  /** Neither on: the plan is only shown. */
  logging: boolean;
  getVal: (exId: string, side: Side, i: number, kind: SetKind) => string;
  lastVal: (exId: string, side: Side, i: number, kind: SetKind) => string;
  getReps: (exId: string, side: Side, i: number, kind: SetKind) => string;
  lastReps: (exId: string, side: Side, i: number, kind: SetKind) => string;
  isRecord: (exId: string, side: Side, i: number, type: ExerciseType) => boolean;
  onOpenInfo: (exId: string) => void;
  onOpenEntry: (
    exId: string,
    side: Side,
    i: number,
    name: string,
    type: ExerciseType,
    kind: SetKind,
  ) => void;
  actions: ExerciseActions;
  progress: ProgressActions;
  timerActions: TimerActions;
  blockActions: BlockActions;
  onStartRest: (seconds: number) => void;
}

interface GroupHeadProps {
  group: ExerciseGroup;
  members: Exercise[];
  editing: boolean;
  logging: boolean;
  onSetRest: (seconds: number) => void;
  onStartRest: (seconds: number) => void;
}

/**
 * What a group is and how it runs: two exercises done in turns are a superset, more a circuit. In
 * the editor it takes the rest after each round; in the log it can start that rest by hand.
 */
function GroupHead({ group, members, editing, logging, onSetRest, onStartRest }: GroupHeadProps) {
  const label = members.length === 2 ? 'Supersatz' : 'Zirkel';
  const rounds = Math.max(0, ...members.flatMap((x) => exerciseTracks(x).map((t) => t.count)));
  const rest = group.restSec;
  if (editing) {
    return (
      <div className={styles.groupHead}>
        <span className={styles.groupLabel}>{label}</span>
        <label className={styles.restField}>
          Pause nach jeder Runde (s)
          <NumberInput
            inputMode="numeric"
            min={0}
            max={MAX_GROUP_REST_SEC}
            value={rest ?? 0}
            onChange={onSetRest}
          />
        </label>
      </div>
    );
  }
  return (
    <div className={styles.groupHead}>
      <span className={styles.groupLabel}>{label}</span>
      <span className={styles.groupSpec}>
        {`${rounds} Runden${rest ? `  ·  ${formatClock(rest)} Pause` : ''}`}
      </span>
      {logging && rest ? (
        <button type="button" className={styles.smallButton} onClick={() => onStartRest(rest)}>
          Pause starten
        </button>
      ) : null}
    </div>
  );
}

export function BlockSection({
  block,
  kind,
  blockRef,
  isFirst,
  isLast,
  editing,
  logging,
  getVal,
  lastVal,
  getReps,
  lastReps,
  isRecord,
  onOpenInfo,
  onOpenEntry,
  actions,
  progress,
  timerActions,
  blockActions,
  onStartRest,
}: BlockSectionProps) {
  const kindLabel = kind?.label ?? (block.kind ? BLOCK_KIND_LABEL[block.kind] : '');

  return (
    <section className={styles.block} style={blockAccent(block, kind)}>
      {editing ? (
        <div className={styles.blockEdit}>
          <div className={styles.blockEditRow}>
            <input
              className={styles.blockName}
              maxLength={MAX_LEN.name}
              value={block.name}
              aria-label="Blockname"
              onChange={(e) => blockActions.setBlockName(blockRef, e.target.value)}
            />
            <button
              type="button"
              className={styles.blockKind}
              aria-label={`Blockart: ${kindLabel}`}
              onClick={() => blockActions.pickKind(blockRef)}
            >
              <span className={styles.kindDot} aria-hidden="true" />
              {kindLabel}
              <span className={styles.kindCaret} aria-hidden="true">
                ▾
              </span>
            </button>
          </div>
          <div className={styles.blockEditRow}>
            <button
              type="button"
              className={styles.smallButton}
              disabled={isFirst}
              onClick={() => blockActions.moveBlock(blockRef, -1)}
            >
              ↑ Hoch
            </button>
            <button
              type="button"
              className={styles.smallButton}
              disabled={isLast}
              onClick={() => blockActions.moveBlock(blockRef, 1)}
            >
              ↓ Runter
            </button>
            <button
              type="button"
              className={`${styles.smallButton} ${styles.danger} ${styles.pushRight}`}
              onClick={() => {
                if (
                  window.confirm(
                    `Block "${block.name}" mit allen Übungen löschen? Die dafür eingetragenen Werte werden ebenfalls gelöscht.`,
                  )
                ) {
                  blockActions.deleteBlock(blockRef);
                }
              }}
            >
              Block löschen
            </button>
          </div>
        </div>
      ) : (
        <div className={styles.blockHead}>
          <span className={styles.accentBar} />
          <span className={styles.blockTitle}>{block.name || kindLabel}</span>
        </div>
      )}

      <div className={editing ? undefined : styles.exercises}>
        {blockSegments(block).map(({ group, ex }, si, segments) => {
          const exercises = ex.map((x, xi) => (
            <Fragment key={x.id}>
              {editing ? (
                <ExerciseEditor
                  exercise={x}
                  blockRef={blockRef}
                  actions={actions}
                  timerActions={timerActions}
                />
              ) : (
                <ExerciseCard
                  exercise={x}
                  logging={logging}
                  getVal={getVal}
                  lastVal={lastVal}
                  getReps={getReps}
                  lastReps={lastReps}
                  isRecord={isRecord}
                  onOpenInfo={onOpenInfo}
                  onOpenEntry={onOpenEntry}
                  rating={progress.getRating(x.id)}
                  onRate={(rating) => progress.rate(x.id, rating)}
                  suggestion={progress.suggestNext(x)}
                  onSetStep={(index) => progress.setStep(blockRef, x.id, index)}
                  timers={timerActions.timers}
                  onRunTimer={() => timerActions.run(x)}
                />
              )}
              {editing && group && xi < ex.length - 1 && (
                <button
                  type="button"
                  className={styles.linkButton}
                  onClick={() => actions.unlinkFromNext(blockRef, x.id)}
                >
                  Verbindung lösen
                </button>
              )}
            </Fragment>
          ));
          const last = ex[ex.length - 1];
          return (
            <Fragment key={last.id}>
              {group ? (
                <div className={styles.group}>
                  <GroupHead
                    group={group}
                    members={ex}
                    editing={editing}
                    logging={logging}
                    onSetRest={(sec) => blockActions.setGroupRest(blockRef, group.id, sec)}
                    onStartRest={onStartRest}
                  />
                  <div className={editing ? undefined : styles.exercises}>{exercises}</div>
                </div>
              ) : (
                exercises
              )}
              {editing && si < segments.length - 1 && canLinkWithNext(block, last.id) && (
                <button
                  type="button"
                  className={styles.linkButton}
                  onClick={() => actions.linkWithNext(blockRef, last.id)}
                >
                  ⛓ Im Wechsel mit der nächsten
                </button>
              )}
            </Fragment>
          );
        })}
      </div>

      {editing && (
        <div className={styles.addRow}>
          <button
            type="button"
            className={styles.addButton}
            onClick={() => actions.addExercise(blockRef)}
          >
            + Übung
          </button>
          <button
            type="button"
            className={styles.addButton}
            onClick={() => actions.pickFromLibrary(blockRef)}
          >
            + Aus Bibliothek
          </button>
        </div>
      )}
    </section>
  );
}
