import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type {
  AppState,
  BlockKind,
  BlockRef,
  Day,
  Exercise,
  ExerciseType,
  LibraryExercise,
  Rating,
  SetKind,
  Side,
} from '../types';
import { emptyPlan, uid } from '../data/plan';
import { SET_KIND } from '../data/constants';
import { API_FAILURE, type ApiResult } from '../api/base';
import { loadState, saveState } from '../api/client';
import { ImageQuotaError, uploadImage } from '../api/images';
import { readCache, writeCache } from '../api/offlineStore';
import { prepareImage } from '../utils/image';
import {
  createStateSync,
  SYNC_FAILURE,
  SYNC_STATUS,
  UNKNOWN_REVISION,
  type StateSync,
  type SyncResult,
  type SyncSnapshot,
  type SyncStatus,
} from '../utils/stateSync';
import type { ExerciseSetsField, ExerciseTextField, StepField } from '../state/planOps';
import * as planOps from '../state/planOps';
import * as logOps from '../state/logOps';
import { mergeImport } from '../state/planImport';
import { suggestNextStep } from '../state/progression';
import { setRecord } from '../state/stats';
import { mergeOfflineEdits } from '../state/syncMerge';

/** The device's copy of plan and logs, under the account's key in the offline store. */
const STATE_CACHE = 'state';

/** How often edits kept on the device are tried again; `online` alone misses a weak signal. */
const RETRY_MS = 30_000;

/**
 * A 5xx, a 429 or a lost login can pass; a 400, or a 404 for a deleted category, comes back the
 * same way however often the save is sent.
 */
function toSyncResult<T>(result: ApiResult<T>): SyncResult<T> {
  if (result.ok) return result;
  if (result.kind === API_FAILURE.conflict) return { ok: false, failure: SYNC_FAILURE.conflict };
  const refused =
    result.kind === API_FAILURE.invalid ||
    (result.kind === API_FAILURE.server && (result.status ?? 500) < 500);
  return { ok: false, failure: refused ? SYNC_FAILURE.refused : SYNC_FAILURE.transient };
}

/** Which day is being looked at: the date logs are written under, and the plan shown for it. */
export interface Selection {
  date: string;
  dayId: string;
}

export interface DayInput {
  title: string;
  short: string;
  sessionTypeId: string;
}

/**
 * Plan and logs for the selected day. The selection itself is controlled by the caller, because in
 * log mode it follows what the calendar has scheduled and in edit mode it follows the plan list.
 */
export function useTrainingState(
  notify: (message: string) => void,
  selection: Selection,
  userId: string,
) {
  const [state, setState] = useState<AppState>(() => ({ plan: emptyPlan(), logs: [] }));
  const [open, setOpen] = useState<string | null>(null);
  const [ready, setReady] = useState(false);
  const [syncStatus, setSyncStatus] = useState<SyncStatus>(SYNC_STATUS.synced);
  const sync = useRef<StateSync<AppState> | null>(null);
  const { date: selectedDate, dayId } = selection;

  // `notify` is stable and the account doesn't change while this is mounted, so this runs once.
  // Edits the device kept from last time are shown and sent first; the sync merges them into
  // whatever the server got meanwhile.
  useEffect(() => {
    let cancelled = false;
    let started: StateSync<AppState> | null = null;
    (async () => {
      const kept = await readCache<SyncSnapshot<AppState>>(userId, STATE_CACHE);
      let snapshot = kept?.local ? kept : undefined;
      if (!snapshot) {
        const remote = await loadState();
        if (remote.ok) {
          const { plan, logs } = remote.data.state;
          snapshot = {
            base: { plan: plan ?? emptyPlan(), logs: logs ?? [] },
            revision: remote.data.revision,
            local: null,
          };
        } else if (kept) {
          snapshot = kept;
          notify('Offline — letzter geladener Stand');
        } else {
          notify('Laden fehlgeschlagen — Backend erreichbar?');
        }
      }
      if (cancelled) return;
      // Nothing loaded: the first save fetches and merges rather than replacing the server's data.
      const initial = snapshot ?? {
        base: { plan: emptyPlan(), logs: [] },
        revision: UNKNOWN_REVISION,
        local: null,
      };
      let hadPending = initial.local !== null;
      setState(initial.local ?? initial.base);
      started = createStateSync(
        {
          push: async (value, revision) => toSyncResult(await saveState(value, revision)),
          pull: async () => toSyncResult(await loadState()),
          merge: mergeOfflineEdits,
          store: (next) => void writeCache(userId, STATE_CACHE, next),
          onMerged: setState,
          onStatus: (status) => {
            setSyncStatus(status);
            if (status === SYNC_STATUS.pending) hadPending = true;
            if (status === SYNC_STATUS.synced && hadPending) {
              hadPending = false;
              notify('Offline-Einträge gespeichert');
            }
          },
          onFail: () => notify('Speichern fehlgeschlagen'),
        },
        initial,
      );
      sync.current = started;
      setReady(true);
    })();
    return () => {
      cancelled = true;
      started?.dispose();
      sync.current = null;
    };
  }, [notify, userId]);

  useEffect(() => {
    if (syncStatus !== SYNC_STATUS.pending) return;
    const retry = () => sync.current?.retry();
    const retryWhenShown = () => {
      if (document.visibilityState === 'visible') retry();
    };
    const timer = window.setInterval(retry, RETRY_MS);
    window.addEventListener('online', retry);
    document.addEventListener('visibilitychange', retryWhenShown);
    return () => {
      window.clearInterval(timer);
      window.removeEventListener('online', retry);
      document.removeEventListener('visibilitychange', retryWhenShown);
    };
  }, [syncStatus]);

  const settled = useCallback(() => sync.current?.settled() ?? Promise.resolve(false), []);

  const updatePlan = useCallback((updater: (p: AppState['plan']) => AppState['plan']) => {
    setState((prev) => {
      const next = { ...prev, plan: updater(prev.plan) };
      sync.current?.edit(next);
      return next;
    });
  }, []);

  const updateLogs = useCallback((updater: (l: AppState['logs']) => AppState['logs']) => {
    setState((prev) => {
      const next = { ...prev, logs: updater(prev.logs) };
      sync.current?.edit(next);
      return next;
    });
  }, []);

  /** Returns the new plan so the caller can select it. */
  const addDay = useCallback(
    (input: DayInput) => {
      const day: Day = { id: uid(), ...input, blocks: [] };
      updatePlan((p) => planOps.addDay(p, day));
      return day;
    },
    [updatePlan],
  );
  const updateDay = useCallback(
    (targetDayId: string, input: DayInput) =>
      updatePlan((p) => planOps.updateDay(p, targetDayId, input)),
    [updatePlan],
  );
  const importDays = useCallback(
    (days: Day[], warmup: string[]) => updatePlan((p) => mergeImport(p, days, warmup)),
    [updatePlan],
  );
  const deleteDay = useCallback(
    (targetDayId: string) => updatePlan((p) => planOps.deleteDay(p, targetDayId)),
    [updatePlan],
  );

  const addBlock = useCallback(
    (forDayId: string) => updatePlan((p) => planOps.addBlockToDay(p, forDayId)),
    [updatePlan],
  );
  const deleteBlock = useCallback(
    (ref: BlockRef) => updatePlan((p) => planOps.deleteBlock(p, ref)),
    [updatePlan],
  );
  const moveBlock = useCallback(
    (ref: BlockRef, dir: -1 | 1) => updatePlan((p) => planOps.moveBlock(p, ref, dir)),
    [updatePlan],
  );
  const setBlockName = useCallback(
    (ref: BlockRef, name: string) => updatePlan((p) => planOps.setBlockName(p, ref, name)),
    [updatePlan],
  );
  const setBlockKind = useCallback(
    (ref: BlockRef, kind: BlockKind) => updatePlan((p) => planOps.setBlockKind(p, ref, kind)),
    [updatePlan],
  );

  const addExercise = useCallback(
    (ref: BlockRef) => updatePlan((p) => planOps.addExercise(p, ref)),
    [updatePlan],
  );
  const addLibraryExercise = useCallback(
    (ref: BlockRef, entry: LibraryExercise, imageIds: string[]) =>
      updatePlan((p) => planOps.addLibraryExercise(p, ref, entry, imageIds)),
    [updatePlan],
  );
  const deleteExercise = useCallback(
    (ref: BlockRef, exId: string) => updatePlan((p) => planOps.deleteExercise(p, ref, exId)),
    [updatePlan],
  );
  const moveExercise = useCallback(
    (ref: BlockRef, exId: string, dir: -1 | 1) =>
      updatePlan((p) => planOps.moveExercise(p, ref, exId, dir)),
    [updatePlan],
  );
  const linkWithNext = useCallback(
    (ref: BlockRef, exId: string) => updatePlan((p) => planOps.linkWithNext(p, ref, exId)),
    [updatePlan],
  );
  const unlinkFromNext = useCallback(
    (ref: BlockRef, exId: string) => updatePlan((p) => planOps.unlinkFromNext(p, ref, exId)),
    [updatePlan],
  );
  const setGroupRest = useCallback(
    (ref: BlockRef, groupId: string, restSec: number | undefined) =>
      updatePlan((p) => planOps.setGroupRest(p, ref, groupId, restSec)),
    [updatePlan],
  );
  const setExerciseUni = useCallback(
    (ref: BlockRef, exId: string, uni: boolean) =>
      updatePlan((p) => planOps.setExerciseUni(p, ref, exId, uni)),
    [updatePlan],
  );
  const setExerciseType = useCallback(
    (ref: BlockRef, exId: string, type: Exercise['type']) =>
      updatePlan((p) => planOps.setExerciseType(p, ref, exId, type)),
    [updatePlan],
  );
  const setExerciseTimer = useCallback(
    (ref: BlockRef, exId: string, timerId: string | undefined) =>
      updatePlan((p) => planOps.setExerciseTimer(p, ref, exId, timerId)),
    [updatePlan],
  );
  const clearTimer = useCallback(
    (timerId: string) => updatePlan((p) => planOps.clearTimer(p, timerId)),
    [updatePlan],
  );
  const setExerciseText = useCallback(
    (ref: BlockRef, exId: string, field: ExerciseTextField, value: string) =>
      updatePlan((p) => planOps.setExerciseText(p, ref, exId, field, value)),
    [updatePlan],
  );
  const setExerciseSets = useCallback(
    (ref: BlockRef, exId: string, field: ExerciseSetsField, value: number) =>
      updatePlan((p) => planOps.setExerciseSets(p, ref, exId, field, value)),
    [updatePlan],
  );
  const setExerciseWarmupSets = useCallback(
    (ref: BlockRef, exId: string, value: number) =>
      updatePlan((p) => planOps.setExerciseWarmupSets(p, ref, exId, value)),
    [updatePlan],
  );
  const setExerciseRest = useCallback(
    (ref: BlockRef, exId: string, value: number) =>
      updatePlan((p) => planOps.setExerciseRest(p, ref, exId, value)),
    [updatePlan],
  );

  const addExerciseStep = useCallback(
    (ref: BlockRef, exId: string) => updatePlan((p) => planOps.addExerciseStep(p, ref, exId)),
    [updatePlan],
  );
  const setExerciseStepField = useCallback(
    (ref: BlockRef, exId: string, index: number, field: StepField, value: string) =>
      updatePlan((p) => planOps.setExerciseStepField(p, ref, exId, index, field, value)),
    [updatePlan],
  );
  const removeExerciseStep = useCallback(
    (ref: BlockRef, exId: string, index: number) =>
      updatePlan((p) => planOps.removeExerciseStep(p, ref, exId, index)),
    [updatePlan],
  );
  const setExerciseStep = useCallback(
    (ref: BlockRef, exId: string, index: number) =>
      updatePlan((p) => planOps.setExerciseStep(p, ref, exId, index)),
    [updatePlan],
  );

  /**
   * The pictures are uploaded first and the plan only ever stores the ids that came back, so a
   * failed upload leaves no gap. One after another rather than in parallel: each is a full photo
   * being re-encoded and sent, often over mobile data. The plan is saved once, after the last.
   */
  const addExerciseImages = useCallback(
    async (ref: BlockRef, exId: string, files: File[]) => {
      const ids: string[] = [];
      let failed = 0;
      let quotaReached = false;
      for (const file of files) {
        try {
          const uploaded = await uploadImage(await prepareImage(file));
          if (uploaded) ids.push(uploaded.id);
          else failed++;
        } catch (err) {
          // Every further upload would be refused the same way, so stop sending photos.
          if (err instanceof ImageQuotaError) {
            quotaReached = true;
            break;
          }
          console.error(err);
          failed++;
        }
      }
      if (quotaReached) {
        notify('Speicherlimit für Bilder erreicht — entferne alte Bilder, um neue hinzuzufügen');
      } else if (failed) {
        notify(
          failed === 1
            ? 'Ein Bild konnte nicht hochgeladen werden'
            : `${failed} Bilder konnten nicht hochgeladen werden`,
        );
      }
      if (ids.length) updatePlan((p) => planOps.addExerciseImages(p, ref, exId, ids));
    },
    [notify, updatePlan],
  );
  const removeExerciseImage = useCallback(
    (ref: BlockRef, exId: string, imageId: string) =>
      updatePlan((p) => planOps.removeExerciseImage(p, ref, exId, imageId)),
    [updatePlan],
  );

  const addWarmupItem = useCallback(
    () => updatePlan((p) => planOps.addWarmupItem(p)),
    [updatePlan],
  );
  const deleteWarmupItem = useCallback(
    (index: number) => updatePlan((p) => planOps.deleteWarmupItem(p, index)),
    [updatePlan],
  );
  const moveWarmupItem = useCallback(
    (index: number, dir: -1 | 1) => updatePlan((p) => planOps.moveWarmupItem(p, index, dir)),
    [updatePlan],
  );
  const setWarmupText = useCallback(
    (index: number, value: string) => updatePlan((p) => planOps.setWarmupText(p, index, value)),
    [updatePlan],
  );

  const setVal = useCallback(
    (exId: string, side: Side, i: number, kind: SetKind, value: string, reps = '') =>
      updateLogs((l) => logOps.setVal(l, selectedDate, dayId, exId, side, i, value, reps, kind)),
    [updateLogs, selectedDate, dayId],
  );
  const setRating = useCallback(
    (exId: string, rating: Rating | null) =>
      updateLogs((l) => logOps.setRating(l, selectedDate, dayId, exId, rating)),
    [updateLogs, selectedDate, dayId],
  );
  const toggleWarmupItem = useCallback(
    (index: number) => updateLogs((l) => logOps.toggleWarmup(l, selectedDate, dayId, index)),
    [updateLogs, selectedDate, dayId],
  );

  const log = useMemo(
    () => logOps.findLog(state.logs, selectedDate, dayId),
    [state.logs, selectedDate, dayId],
  );
  const previous = useMemo(
    () => logOps.lastSets(state.logs, selectedDate),
    [state.logs, selectedDate],
  );

  const getVal = useCallback(
    (exId: string, side: Side, i: number, kind: SetKind) => logOps.getVal(log, exId, side, i, kind),
    [log],
  );
  const getReps = useCallback(
    (exId: string, side: Side, i: number, kind: SetKind) =>
      logOps.getReps(log, exId, side, i, kind),
    [log],
  );
  const lastVal = useCallback(
    (exId: string, side: Side, i: number, kind: SetKind) =>
      previous.get(logOps.positionKey(exId, side, i, kind))?.value ?? '',
    [previous],
  );
  const lastReps = useCallback(
    (exId: string, side: Side, i: number, kind: SetKind) =>
      previous.get(logOps.positionKey(exId, side, i, kind))?.reps ?? '',
    [previous],
  );
  const isRecord = useCallback(
    (exId: string, side: Side, i: number, type: ExerciseType) =>
      log !== undefined &&
      setRecord(
        state.logs,
        { date: log.date, dayId: log.dayId, exId, side, index: i },
        type,
        logOps.getVal(log, exId, side, i, SET_KIND.work),
        logOps.getReps(log, exId, side, i, SET_KIND.work),
      ) !== null,
    [state.logs, log],
  );
  const getRating = useCallback((exId: string) => logOps.getRating(log, exId), [log]);
  const suggestNext = useCallback(
    (x: Exercise) => suggestNextStep(x, state.logs, selectedDate),
    [state.logs, selectedDate],
  );

  return {
    plan: state.plan,
    logs: state.logs,
    dayId,
    selectedDate,
    open,
    ready,
    syncStatus,
    settled,
    day: planOps.curDay(state.plan, dayId),
    log,
    findExercise: (id: string) => planOps.findExercise(state.plan, id),
    setOpen,
    getVal,
    getReps,
    lastVal,
    lastReps,
    isRecord,
    setVal,
    getRating,
    setRating,
    suggestNext,
    toggleWarmupItem,
    addDay,
    updateDay,
    importDays,
    deleteDay,
    addBlock,
    deleteBlock,
    moveBlock,
    setBlockName,
    setBlockKind,
    addExercise,
    addLibraryExercise,
    deleteExercise,
    moveExercise,
    linkWithNext,
    unlinkFromNext,
    setGroupRest,
    setExerciseUni,
    setExerciseType,
    setExerciseTimer,
    clearTimer,
    setExerciseText,
    setExerciseSets,
    setExerciseWarmupSets,
    setExerciseRest,
    addExerciseStep,
    setExerciseStepField,
    removeExerciseStep,
    setExerciseStep,
    addExerciseImages,
    removeExerciseImage,
    addWarmupItem,
    deleteWarmupItem,
    moveWarmupItem,
    setWarmupText,
  };
}
