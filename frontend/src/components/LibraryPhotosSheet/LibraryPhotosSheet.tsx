import { useState } from 'react';
import type { LibraryExercise } from '../../types';
import { MAX_IMAGES } from '../../data/constants';
import { setLibraryPhotos, uploadLibraryPhoto } from '../../api/admin';
import { prepareImage } from '../../utils/image';
import { PhotoThumb } from '../PhotoThumb/PhotoThumb';
import styles from './LibraryPhotosSheet.module.scss';

interface LibraryPhotosSheetProps {
  entry: LibraryExercise;
  onSaved: () => void;
}

/**
 * An admin's view of a built-in entry: only its photos, which belong to the library rather than to
 * the admin. Name and text come from the dataset, whose next import would put them back.
 */
export function LibraryPhotosSheet({ entry, onSaved }: LibraryPhotosSheetProps) {
  const [imageIds, setImageIds] = useState(entry.imageIds ?? []);
  const [uploading, setUploading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const room = MAX_IMAGES - imageIds.length;

  const add = async (input: HTMLInputElement) => {
    const files = Array.from(input.files ?? []).slice(0, room);
    if (!files.length) return;
    setError(null);
    setUploading(true);
    const added: string[] = [];
    for (const file of files) {
      const id = await uploadLibraryPhoto(await prepareImage(file));
      if (id) added.push(id);
    }
    setUploading(false);
    setImageIds((current) => [...current, ...added]);
    if (added.length < files.length) setError('Nicht alle Bilder konnten hochgeladen werden.');
    // Cleared so picking the same file again still counts as a change.
    input.value = '';
  };

  const save = async () => {
    setError(null);
    setSaving(true);
    const saved = await setLibraryPhotos(entry.id, imageIds);
    setSaving(false);
    if (saved) onSaved();
    else setError('Speichern fehlgeschlagen — Backend erreichbar?');
  };

  return (
    <div>
      <h2 className={styles.title}>Bilder: {entry.name}</h2>
      <div className={styles.sub}>
        Die Bilder gehören der Bibliothek, nicht deinem Konto. Alle sehen sie, und wer die Übung
        übernimmt, bekommt eine Kopie.
      </div>

      {imageIds.length > 0 && (
        <div className={styles.photos}>
          {imageIds.map((imageId) => (
            <PhotoThumb
              key={imageId}
              imageId={imageId}
              onRemove={() => setImageIds(imageIds.filter((i) => i !== imageId))}
            />
          ))}
        </div>
      )}
      <div className={styles.field}>
        <label htmlFor="library-photos">Bilder hinzufügen</label>
        {room > 0 ? (
          <input
            id="library-photos"
            type="file"
            accept="image/*"
            multiple
            disabled={uploading}
            onChange={(e) => void add(e.currentTarget)}
          />
        ) : (
          <span className={styles.hint}>Höchstens {MAX_IMAGES} Bilder pro Übung.</span>
        )}
        {uploading && <span className={styles.hint}>lädt …</span>}
      </div>

      {error && <div className={styles.error}>{error}</div>}

      <button type="button" className={styles.solid} onClick={save} disabled={uploading || saving}>
        Bilder speichern
      </button>
    </div>
  );
}
