import { useState } from 'react';
import type { BlockKindKey, LibraryEntryInput, LibraryExercise } from '../../types';
import {
  BLOCK_KINDS,
  BLOCK_KIND_LABEL,
  LIBRARY_TYPES,
  MAX_LIBRARY_ENTRIES,
  UNIT,
} from '../../data/constants';
import { deleteLibraryEntry, saveLibraryEntry } from '../../api/library';
import { PhotoThumb } from '../PhotoThumb/PhotoThumb';
import styles from './LibraryEntrySheet.module.scss';

interface LibraryEntrySheetProps {
  initial: LibraryEntryInput;
  /** The own entry being edited; without it, saving creates a new one. */
  id?: string;
  onSaved: (entry: LibraryExercise) => void;
  onDeleted?: () => void;
}

/** Saves an exercise to the user's own library, or edits or deletes an entry already there. */
export function LibraryEntrySheet({ initial, id, onSaved, onDeleted }: LibraryEntrySheetProps) {
  const [name, setName] = useState(initial.name);
  const [type, setType] = useState(initial.type);
  const [uni, setUni] = useState(initial.uni);
  const [blockKind, setBlockKind] = useState<BlockKindKey | undefined>(initial.blockKind);
  const [sets, setSets] = useState(initial.sets == null ? '' : String(initial.sets));
  const [reps, setReps] = useState(initial.reps ?? '');
  const [description, setDescription] = useState(initial.description ?? '');
  const [shared, setShared] = useState(initial.shared);
  const [imageIds, setImageIds] = useState(initial.imageIds ?? []);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const editing = id != null;

  const save = async () => {
    setError(null);
    setBusy(true);
    const result = await saveLibraryEntry(
      {
        name: name.trim(),
        type,
        uni,
        blockKind,
        sets: sets === '' ? undefined : Math.min(99, Math.max(0, Math.round(Number(sets)))),
        reps: reps.trim() || undefined,
        description: description.trim() ? description : undefined,
        shared,
        imageIds,
      },
      id,
    );
    setBusy(false);
    if (result === 'name-taken')
      setError(
        shared
          ? 'Den Namen gibt es schon — bei dir oder in der Bibliothek. Zum Teilen braucht die Übung einen eigenen Namen.'
          : 'Du hast schon eine Übung mit diesem Namen.',
      );
    else if (result === 'full')
      setError(`Deine Bibliothek ist voll (${MAX_LIBRARY_ENTRIES} Übungen) — lösche zuerst eine.`);
    else if (result === 'failed') setError('Speichern fehlgeschlagen — Backend erreichbar?');
    else onSaved(result);
  };

  const remove = async () => {
    if (id == null || !window.confirm(`„${initial.name}“ aus deiner Bibliothek löschen?`)) return;
    setError(null);
    setBusy(true);
    const ok = await deleteLibraryEntry(id);
    setBusy(false);
    if (ok) onDeleted?.();
    else setError('Löschen fehlgeschlagen — Backend erreichbar?');
  };

  return (
    <div>
      <h2 className={styles.title}>{editing ? 'Übung bearbeiten' : 'In Bibliothek speichern'}</h2>
      <div className={styles.sub}>
        {editing
          ? 'Übungen, die schon in einem Plan stehen, bleiben, wie sie sind.'
          : 'Notiz und Progression bleiben im Plan — sie gehören zu deinem Training.'}
      </div>

      <div className={styles.field}>
        <label htmlFor="entry-name">Übung</label>
        <input
          id="entry-name"
          maxLength={255}
          value={name}
          onChange={(e) => setName(e.target.value)}
        />
      </div>
      <div className={styles.grid}>
        <div className={styles.field}>
          <label htmlFor="entry-type">Belastung</label>
          <select
            id="entry-type"
            value={type}
            onChange={(e) => setType(e.target.value as LibraryEntryInput['type'])}
          >
            {LIBRARY_TYPES.map((t) => (
              <option key={t} value={t}>
                {UNIT[t]}
              </option>
            ))}
          </select>
        </div>
        <div className={styles.field}>
          <label htmlFor="entry-kind">Blockart</label>
          <select
            id="entry-kind"
            value={blockKind ?? ''}
            onChange={(e) =>
              setBlockKind((e.target.value || undefined) as BlockKindKey | undefined)
            }
          >
            <option value="">—</option>
            {BLOCK_KINDS.map((kind) => (
              <option key={kind} value={kind}>
                {BLOCK_KIND_LABEL[kind]}
              </option>
            ))}
          </select>
        </div>
        <div className={styles.field}>
          <label htmlFor="entry-sets">Sätze</label>
          <input
            id="entry-sets"
            type="number"
            inputMode="numeric"
            min={0}
            max={99}
            value={sets}
            onChange={(e) => setSets(e.target.value)}
          />
        </div>
        <div className={styles.field}>
          <label htmlFor="entry-reps">Wiederholungen</label>
          <input
            id="entry-reps"
            maxLength={64}
            value={reps}
            onChange={(e) => setReps(e.target.value)}
          />
        </div>
      </div>
      <label className={styles.checkRow}>
        <input type="checkbox" checked={uni} onChange={(e) => setUni(e.target.checked)} />
        <span>Links / rechts getrennt</span>
      </label>
      <div className={styles.field}>
        <label htmlFor="entry-desc">Anleitung</label>
        <textarea
          id="entry-desc"
          rows={4}
          maxLength={20000}
          value={description}
          onChange={(e) => setDescription(e.target.value)}
        />
      </div>
      {imageIds.length > 0 && (
        <div className={styles.field}>
          <label>Bilder — wer die Übung übernimmt, bekommt eine Kopie</label>
          <div className={styles.photos}>
            {imageIds.map((imageId) => (
              <PhotoThumb
                key={imageId}
                imageId={imageId}
                onRemove={() => setImageIds(imageIds.filter((i) => i !== imageId))}
              />
            ))}
          </div>
        </div>
      )}
      <label className={styles.checkRow}>
        <input type="checkbox" checked={shared} onChange={(e) => setShared(e.target.checked)} />
        <span>Mit allen teilen — ohne deinen Namen</span>
      </label>
      {shared && (
        <div className={styles.hint}>
          Geteilt wird nur unter einem Namen, den es in der Bibliothek noch nicht gibt — eine
          unveränderte Übung aus der Bibliothek behältst du privat.
        </div>
      )}

      {error && <div className={styles.error}>{error}</div>}

      <button type="button" className={styles.solid} onClick={save} disabled={busy || !name.trim()}>
        {editing ? 'Änderungen speichern' : 'Speichern'}
      </button>
      {editing && onDeleted && (
        <button type="button" className={styles.danger} onClick={remove} disabled={busy}>
          Aus Bibliothek löschen
        </button>
      )}
    </div>
  );
}
