import { useState } from 'react';
import type { BlockRef, Exercise, ExerciseType } from '../../types';
import {
  EXERCISE_TYPES,
  MAX_EXERCISE_REST_SEC,
  MAX_IMAGES,
  MAX_LEN,
  MAX_STEPS,
  MAX_WARMUP_SETS,
  TEXTY,
  UNIT,
  WITH_WARMUP,
} from '../../data/constants';
import { NumberInput } from '../NumberInput/NumberInput';
import { PhotoThumb } from '../PhotoThumb/PhotoThumb';
import { timerSummary } from '../../state/timerOps';
import type { ExerciseActions, TimerActions } from '../actions';
import styles from './ExerciseEditor.module.scss';

interface ExerciseEditorProps {
  exercise: Exercise;
  blockRef: BlockRef;
  actions: ExerciseActions;
  timerActions: TimerActions;
}

/**
 * The planned progression: one row per step, the current one marked. Empty sets and reps keep the
 * plan's, which the placeholders show; an empty target value leaves entries to what was logged.
 */
function Steps({
  exercise: x,
  blockRef,
  actions,
}: Pick<ExerciseEditorProps, 'exercise' | 'blockRef' | 'actions'>) {
  const steps = x.steps ?? [];
  const at = x.step ?? 0;
  const planSets = x.uni ? `${x.setsL || 0}/${x.setsR || 0}` : String(x.sets);
  return (
    <div className={`${styles.field} ${styles.wide}`}>
      <label>Progression — Stufen, z. B. W1, W2, Taper</label>
      {steps.map((s, i) => (
        <div key={i} className={styles.stepRow}>
          <input
            type="radio"
            name={`step-${x.id}`}
            aria-label={`${s.name || `Stufe ${i + 1}`} ist die aktuelle Stufe`}
            checked={i === at}
            onChange={() => actions.setStep(blockRef, x.id, i)}
          />
          <input
            className={styles.stepName}
            aria-label="Name der Stufe"
            maxLength={MAX_LEN.stepName}
            value={s.name}
            onChange={(e) => actions.setStepField(blockRef, x.id, i, 'name', e.target.value)}
          />
          <input
            className={styles.stepNumber}
            type="number"
            inputMode="numeric"
            aria-label="Sätze dieser Stufe"
            placeholder={planSets}
            value={s.sets ?? ''}
            onChange={(e) => actions.setStepField(blockRef, x.id, i, 'sets', e.target.value)}
          />
          <span className={styles.times}>×</span>
          <input
            className={styles.stepNumber}
            aria-label="Wiederholungen dieser Stufe"
            maxLength={MAX_LEN.reps}
            placeholder={x.reps}
            value={s.reps ?? ''}
            onChange={(e) => actions.setStepField(blockRef, x.id, i, 'reps', e.target.value)}
          />
          <button
            type="button"
            className={styles.stepRemove}
            aria-label={`Stufe ${s.name || i + 1} entfernen`}
            onClick={() => actions.removeStep(blockRef, x.id, i)}
          >
            ×
          </button>
          <div className={styles.stepExtra}>
            <input
              className={styles.stepValue}
              aria-label={`Zielwert dieser Stufe in ${UNIT[x.type]}`}
              placeholder={UNIT[x.type]}
              maxLength={MAX_LEN.stepTarget}
              type={TEXTY[x.type] ? 'text' : 'number'}
              inputMode={TEXTY[x.type] ? undefined : 'decimal'}
              step={TEXTY[x.type] ? undefined : 'any'}
              value={s.target ?? ''}
              onChange={(e) => actions.setStepField(blockRef, x.id, i, 'target', e.target.value)}
            />
            <input
              className={styles.stepText}
              aria-label="Hinweis zu dieser Stufe"
              placeholder="Hinweis, z. B. Seil als Kniehebelauf"
              maxLength={MAX_LEN.stepText}
              value={s.text ?? ''}
              onChange={(e) => actions.setStepField(blockRef, x.id, i, 'text', e.target.value)}
            />
          </div>
        </div>
      ))}
      {steps.length < MAX_STEPS && (
        <div>
          <button
            type="button"
            className={styles.smallButton}
            onClick={() => actions.addStep(blockRef, x.id)}
          >
            + Stufe
          </button>
        </div>
      )}
    </div>
  );
}

/** The picker's "new timer" entry: not a timer id, it opens the form for one. */
const NEW_TIMER = 'new';

/** Which timer an interval exercise runs, in the slots reps and sides take for other types. */
function TimerPicker({ exercise: x, blockRef, actions, timerActions }: ExerciseEditorProps) {
  const { timers, manage } = timerActions;
  return (
    <div className={styles.field}>
      <label htmlFor={`timer-${x.id}`}>Timer</label>
      <select
        id={`timer-${x.id}`}
        value={x.timerId ?? ''}
        onChange={(e) => {
          const value = e.target.value;
          if (value === NEW_TIMER) manage({ ref: blockRef, exId: x.id });
          else actions.setTimer(blockRef, x.id, value || undefined);
        }}
      >
        <option value="">Kein Timer</option>
        {timers.map((t) => (
          <option key={t.id} value={t.id}>
            {t.name} · {timerSummary(t)}
          </option>
        ))}
        <option value={NEW_TIMER}>Neuer Timer …</option>
      </select>
      <button type="button" className={styles.linkButton} onClick={() => manage()}>
        Timer verwalten
      </button>
    </div>
  );
}

export function ExerciseEditor({
  exercise: x,
  blockRef,
  actions,
  timerActions,
}: ExerciseEditorProps) {
  const [uploading, setUploading] = useState(false);
  const interval = x.type === 'interval';
  const imageIds = x.imageIds ?? [];
  const room = MAX_IMAGES - imageIds.length;

  const pickImages = async (input: HTMLInputElement) => {
    // Beyond the limit the backend would refuse the whole plan save, so the extras are left out.
    const files = Array.from(input.files ?? []).slice(0, room);
    if (!files.length) return;
    setUploading(true);
    await actions.addImages(blockRef, x.id, files);
    setUploading(false);
    // Cleared so picking the same file again still counts as a change.
    input.value = '';
  };

  return (
    <div className={styles.editor}>
      <div className={`${styles.field} ${styles.wide}`}>
        <label htmlFor={`name-${x.id}`}>Übung</label>
        <input
          id={`name-${x.id}`}
          maxLength={MAX_LEN.name}
          value={x.name}
          onChange={(e) => actions.setText(blockRef, x.id, 'name', e.target.value)}
        />
      </div>
      <div className={styles.grid}>
        <div className={styles.field}>
          <label htmlFor={`type-${x.id}`}>Belastung</label>
          <select
            id={`type-${x.id}`}
            value={x.type}
            onChange={(e) => actions.setType(blockRef, x.id, e.target.value as ExerciseType)}
          >
            {EXERCISE_TYPES.map((t) => (
              <option key={t} value={t}>
                {UNIT[t]}
              </option>
            ))}
          </select>
        </div>
        {interval ? (
          <TimerPicker
            exercise={x}
            blockRef={blockRef}
            actions={actions}
            timerActions={timerActions}
          />
        ) : (
          <>
            <div className={styles.field}>
              <label htmlFor={`reps-${x.id}`}>Wiederholungen</label>
              <input
                id={`reps-${x.id}`}
                maxLength={MAX_LEN.reps}
                value={x.reps}
                onChange={(e) => actions.setText(blockRef, x.id, 'reps', e.target.value)}
              />
            </div>
            <div className={styles.field}>
              <label htmlFor={`uni-${x.id}`}>Seiten</label>
              <select
                id={`uni-${x.id}`}
                value={x.uni ? '1' : '0'}
                onChange={(e) => actions.setUni(blockRef, x.id, e.target.value === '1')}
              >
                <option value="0">Beidseitig</option>
                <option value="1">Links / rechts</option>
              </select>
            </div>
          </>
        )}
        {x.uni && !interval ? (
          <div className={styles.field}>
            <label>Sätze L / R</label>
            <div className={styles.setsRow}>
              <NumberInput
                inputMode="numeric"
                aria-label="Sätze links"
                value={x.setsL || 0}
                onChange={(n) => actions.setSets(blockRef, x.id, 'setsL', n)}
              />
              <NumberInput
                inputMode="numeric"
                aria-label="Sätze rechts"
                value={x.setsR || 0}
                onChange={(n) => actions.setSets(blockRef, x.id, 'setsR', n)}
              />
            </div>
          </div>
        ) : (
          <div className={styles.field}>
            <label htmlFor={`sets-${x.id}`}>{interval ? 'Runden' : 'Sätze'}</label>
            <NumberInput
              id={`sets-${x.id}`}
              inputMode="numeric"
              value={(!x.uni && x.sets) || 1}
              onChange={(n) => actions.setSets(blockRef, x.id, 'sets', n)}
            />
          </div>
        )}
        {WITH_WARMUP[x.type] && (
          <div className={styles.field}>
            <label htmlFor={`warmup-${x.id}`}>Aufwärmsätze</label>
            <NumberInput
              id={`warmup-${x.id}`}
              inputMode="numeric"
              min={0}
              max={MAX_WARMUP_SETS}
              value={x.warmupSets ?? 0}
              onChange={(n) => actions.setWarmupSets(blockRef, x.id, n)}
            />
          </div>
        )}
        {/* A grouped exercise rests after the round, as its group says; a timer runs its own rests. */}
        {!interval && !x.groupId && (
          <div className={styles.field}>
            <label htmlFor={`rest-${x.id}`}>Pause nach jedem Satz (s)</label>
            <NumberInput
              id={`rest-${x.id}`}
              inputMode="numeric"
              min={0}
              max={MAX_EXERCISE_REST_SEC}
              value={x.restSec ?? 0}
              onChange={(n) => actions.setRest(blockRef, x.id, n)}
            />
          </div>
        )}
        <Steps exercise={x} blockRef={blockRef} actions={actions} />
        <div className={`${styles.field} ${styles.wide}`}>
          <label htmlFor={`note-${x.id}`}>Notiz — kurzer Hinweis unter der Übung</label>
          <input
            id={`note-${x.id}`}
            maxLength={MAX_LEN.note}
            value={x.note ?? ''}
            onChange={(e) => actions.setText(blockRef, x.id, 'note', e.target.value)}
          />
        </div>
        <div className={`${styles.field} ${styles.wide}`}>
          <label htmlFor={`desc-${x.id}`}>Anleitung — Text hinter dem i</label>
          <textarea
            id={`desc-${x.id}`}
            rows={4}
            maxLength={MAX_LEN.desc}
            value={x.desc ?? ''}
            onChange={(e) => actions.setText(blockRef, x.id, 'desc', e.target.value)}
          />
        </div>
        <div className={`${styles.field} ${styles.wide}`}>
          <label htmlFor={`image-${x.id}`}>Bilder — Aufbau, zum Beispiel Kastenhöhe</label>
          {imageIds.length > 0 && (
            <div className={styles.thumbs}>
              {imageIds.map((id) => (
                <PhotoThumb
                  key={id}
                  imageId={id}
                  onRemove={() => actions.removeImage(blockRef, x.id, id)}
                />
              ))}
            </div>
          )}
          <div className={styles.imageRow}>
            {room > 0 ? (
              <input
                id={`image-${x.id}`}
                className={styles.file}
                type="file"
                accept="image/*"
                multiple
                disabled={uploading}
                onChange={(e) => void pickImages(e.currentTarget)}
              />
            ) : (
              <span className={styles.hint}>Höchstens {MAX_IMAGES} Bilder pro Übung.</span>
            )}
            {uploading && <span className={styles.hint}>lädt …</span>}
          </div>
        </div>
      </div>
      <div className={styles.buttonRow}>
        <button
          type="button"
          className={styles.smallButton}
          onClick={() => actions.moveExercise(blockRef, x.id, -1)}
        >
          ↑ Hoch
        </button>
        <button
          type="button"
          className={styles.smallButton}
          onClick={() => actions.moveExercise(blockRef, x.id, 1)}
        >
          ↓ Runter
        </button>
        {!interval && (
          <button
            type="button"
            className={styles.smallButton}
            onClick={() => actions.saveToLibrary(blockRef, x.id)}
          >
            In Bibliothek
          </button>
        )}
        <button
          type="button"
          className={`${styles.smallButton} ${styles.danger} ${styles.pushRight}`}
          onClick={() => {
            if (
              window.confirm(
                `Übung "${x.name}" löschen? Die dafür eingetragenen Werte werden ebenfalls gelöscht.`,
              )
            ) {
              actions.deleteExercise(blockRef, x.id);
            }
          }}
        >
          Löschen
        </button>
      </div>
    </div>
  );
}
