import type {
  BlockRef,
  Day,
  ExerciseType,
  LibraryEntryInput,
  LibraryExercise,
  PlannedSession,
  RecurringRule,
  SetKind,
  Side,
} from '../../types';
import type { Release } from '../../utils/whatsNew';

/** Which sheet is open, and the subject it was opened for. */
export type SheetState =
  | { type: 'info'; exId: string }
  | {
      type: 'entry';
      exId: string;
      side: Side;
      index: number;
      kind: SetKind;
      name: string;
      exType: ExerciseType;
    }
  | { type: 'newPlan' }
  | { type: 'importPlan' }
  | { type: 'editPlan'; day: Day }
  | { type: 'addSession'; date: string }
  /** `moveTo` is the day a series occurrence was dragged to, still waiting for its scope. */
  | { type: 'sessionDetail'; session: PlannedSession; moveTo?: string }
  | { type: 'todayPlan' }
  /**
   * The rule is loaded before the sheet opens, so the form can start out filled in. `from` is the
   * date the edit applies from — the occurrence it was opened on, matching "alle künftigen Termine".
   */
  | { type: 'editSeries'; rule: RecurringRule; from: string }
  | { type: 'account' }
  | { type: 'logout' }
  | { type: 'history' }
  | { type: 'calendarFeed' }
  | { type: 'planExport' }
  | { type: 'dataExport' }
  /** Picking the kind of the block at `ref`, and managing the user's own kinds. */
  | { type: 'blockKind'; ref: BlockRef }
  | { type: 'adminUsers' }
  /** With `link`, opened from an exercise's picker: a new timer goes straight onto that exercise. */
  | { type: 'timers'; link?: { ref: BlockRef; exId: string } }
  | { type: 'whatsNew'; releases: Release[] }
  /** Picking an entry adds it to the block at `ref`. */
  | { type: 'library'; ref: BlockRef }
  /**
   * Saving an exercise to the user's library. With `edit`, an own entry is being changed, and the
   * picker it was opened from at `edit.ref` comes back afterwards.
   */
  | { type: 'libraryEntry'; input: LibraryEntryInput; edit?: { id: string; ref: BlockRef } }
  /** An admin managing a built-in entry's photos; the picker at `ref` comes back afterwards. */
  | { type: 'libraryPhotos'; entry: LibraryExercise; ref: BlockRef }
  | null;
