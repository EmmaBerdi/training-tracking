import type {
  Block,
  BlockKind,
  BlockRef,
  Day,
  ExerciseType,
  Mode,
  SessionType,
  SetKind,
  Side,
  WorkoutLog,
} from '../../types';
import { DayHeader } from '../DayHeader/DayHeader';
import { WarmupSection } from '../WarmupSection/WarmupSection';
import { BlockSection } from '../BlockSection/BlockSection';
import { EditBar } from '../EditBar/EditBar';
import { blockKindOf } from '../../state/blockKinds';
import type {
  BlockActions,
  ExerciseActions,
  ProgressActions,
  TimerActions,
  WarmupActions,
} from '../actions';
import styles from './DayView.module.scss';

interface DayViewProps {
  day: Day;
  /** The activity the plan belongs to, named under its title. */
  type: SessionType | undefined;
  mode: Mode;
  /** The plan is being edited; in edit mode otherwise, it is only shown. */
  editing: boolean;
  warmup: string[];
  blockKinds: BlockKind[];
  log: WorkoutLog | undefined;
  warmOpen: boolean;
  onToggleWarmOpen: () => void;
  onToggleWarmupItem: (index: number) => void;
  warmupActions: WarmupActions;
  getVal: (exId: string, side: Side, i: number, kind: SetKind) => string;
  lastVal: (exId: string, side: Side, i: number, kind: SetKind) => string;
  getReps: (exId: string, side: Side, i: number, kind: SetKind) => string;
  lastReps: (exId: string, side: Side, i: number, kind: SetKind) => string;
  /** Whether a working set logged in this workout set a personal record. */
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
  /** Starts the rest after a round of a superset or circuit by hand. */
  onStartRest: (seconds: number) => void;
  onStartEditing: () => void;
  onSaveEditing: () => void;
  onCancelEditing: () => void;
  /** Opens the plan's name and type. */
  onEditPlan: () => void;
  /** Opens the session behind this view; absent in edit mode, where no session is being shown. */
  onOpenSession?: () => void;
  /** Picks another plan for today; absent in edit mode and outside the current month. */
  onPlanToday?: () => void;
}

/** A block's identity within the plan is its position on its day, which is also its React key. */
function refFor(day: Day, index: number): BlockRef {
  return { dayId: day.id, index };
}

export function DayView({
  day,
  type,
  mode,
  editing,
  warmup,
  blockKinds,
  log,
  warmOpen,
  onToggleWarmOpen,
  onToggleWarmupItem,
  warmupActions,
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
  onStartEditing,
  onSaveEditing,
  onCancelEditing,
  onEditPlan,
  onOpenSession,
  onPlanToday,
}: DayViewProps) {
  const logging = mode === 'log';

  return (
    <>
      <DayHeader day={day} type={type} />

      {!logging && (
        <div className={styles.planRow}>
          {editing ? (
            <button type="button" className={styles.planEdit} onClick={onEditPlan}>
              Name & Typ
            </button>
          ) : (
            <button type="button" className={styles.planEdit} onClick={onStartEditing}>
              Bearbeiten
            </button>
          )}
        </div>
      )}

      {/* Without this the only way back to the appointment — its date, its plan, its series — is
          the calendar, because attaching a plan replaces the session view with this one. */}
      {logging && (onOpenSession || onPlanToday) && (
        <div className={styles.planRow}>
          {onOpenSession && (
            <button type="button" className={styles.planEdit} onClick={onOpenSession}>
              Termin bearbeiten
            </button>
          )}
          {onPlanToday && (
            <button type="button" className={styles.planEdit} onClick={onPlanToday}>
              Heute anderes Training
            </button>
          )}
        </div>
      )}

      <WarmupSection
        items={warmup}
        log={log}
        open={warmOpen}
        editing={editing}
        logging={logging}
        onToggleOpen={onToggleWarmOpen}
        onToggleItem={onToggleWarmupItem}
        actions={warmupActions}
      />

      {day.blocks.map((block: Block, index: number) => (
        <BlockSection
          key={`${day.id}-${index}`}
          block={block}
          kind={blockKindOf(block, blockKinds)}
          blockRef={refFor(day, index)}
          isFirst={index === 0}
          isLast={index === day.blocks.length - 1}
          editing={editing}
          logging={logging}
          getVal={getVal}
          lastVal={lastVal}
          getReps={getReps}
          lastReps={lastReps}
          isRecord={isRecord}
          onOpenInfo={onOpenInfo}
          onOpenEntry={onOpenEntry}
          actions={actions}
          progress={progress}
          timerActions={timerActions}
          blockActions={blockActions}
          onStartRest={onStartRest}
        />
      ))}

      {editing && (
        <>
          <div className={`${styles.block} ${styles.editEnd}`}>
            <button
              type="button"
              className={styles.addButton}
              onClick={() => blockActions.addBlock(day.id)}
            >
              + Block hinzufügen
            </button>
          </div>
          <EditBar onCancel={onCancelEditing} onSave={onSaveEditing} />
        </>
      )}
    </>
  );
}
