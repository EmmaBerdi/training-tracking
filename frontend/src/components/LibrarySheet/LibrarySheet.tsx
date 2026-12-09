import { useEffect, useState } from 'react';
import type { BlockKindKey, ExerciseType, LibraryExercise } from '../../types';
import { BLOCK_KINDS, BLOCK_KIND_LABEL, LIBRARY_TYPES, UNIT } from '../../data/constants';
import { deleteLibraryEntry, searchLibrary, type LibraryFilter } from '../../api/library';
import { useExerciseImage } from '../../hooks/useExerciseImage';
import styles from './LibrarySheet.module.scss';

/** Typing pauses this long before a search goes out, so each keystroke doesn't cost a request. */
const SEARCH_DELAY_MS = 250;

interface LibrarySheetProps {
  /** Resolves once the entry is in the plan; copying its photos takes a moment. */
  onPick: (entry: LibraryExercise) => Promise<void>;
  /** Opens one of the user's own entries for editing. */
  onEdit: (entry: LibraryExercise) => void;
  /** For admins only: opens a built-in entry's photos. */
  onManagePhotos?: (entry: LibraryExercise) => void;
}

/** An entry's first photo, where the user can see it before picking; its own component for the hook. */
function Preview({ imageId }: { imageId: string }) {
  const src = useExerciseImage(imageId);
  return src ? (
    <img className={styles.preview} src={src} alt="" />
  ) : (
    <span className={styles.preview} />
  );
}

/** Where an entry comes from, unless it's built in; a shared one never says whose it is. */
function origin(entry: LibraryExercise): string | undefined {
  if (entry.own) return entry.shared ? 'Eigene · geteilt' : 'Eigene';
  return entry.shared ? 'Geteilt' : undefined;
}

function summary(entry: LibraryExercise): string {
  return [
    origin(entry),
    UNIT[entry.type],
    entry.blockKind && BLOCK_KIND_LABEL[entry.blockKind],
    entry.uni && 'L/R',
    entry.imageCount > 0 && (entry.imageCount === 1 ? '1 Bild' : `${entry.imageCount} Bilder`),
  ]
    .filter(Boolean)
    .join(' · ');
}

export function LibrarySheet({ onPick, onEdit, onManagePhotos }: LibrarySheetProps) {
  const [filter, setFilter] = useState<LibraryFilter>({ query: '' });
  // `undefined` until the first answer, `null` when the last search failed.
  const [results, setResults] = useState<LibraryExercise[] | null | undefined>(undefined);
  const [error, setError] = useState<string | null>(null);
  const [picking, setPicking] = useState(false);

  useEffect(() => {
    let cancelled = false;
    const timer = window.setTimeout(() => {
      void searchLibrary(filter).then((found) => {
        if (!cancelled) setResults(found);
      });
    }, SEARCH_DELAY_MS);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [filter]);

  /** An admin taking down what someone else shared; plans that already copied it keep their copy. */
  const remove = async (entry: LibraryExercise) => {
    if (!window.confirm(`Geteilte Übung „${entry.name}“ für alle entfernen?`)) return;
    setError(null);
    if (await deleteLibraryEntry(entry.id)) {
      setResults((current) => current?.filter((e) => e.id !== entry.id));
    } else setError('Entfernen fehlgeschlagen — Backend erreichbar?');
  };

  return (
    <div>
      <h2 className={styles.title}>Übungsbibliothek</h2>
      <div className={styles.sub}>
        Eine Übung antippen, um sie in den Block zu übernehmen; danach passt du sie wie jede andere
        an. Eigene Übungen speicherst du im Plan mit „In Bibliothek“.
      </div>

      <div className={styles.field}>
        <label htmlFor="library-query">Suche</label>
        <input
          id="library-query"
          type="search"
          autoFocus
          placeholder="z. B. squat, plank, row"
          value={filter.query}
          onChange={(e) => setFilter({ ...filter, query: e.target.value })}
        />
      </div>
      <div className={styles.filters}>
        <div className={styles.field}>
          <label htmlFor="library-type">Belastung</label>
          <select
            id="library-type"
            value={filter.type ?? ''}
            onChange={(e) =>
              setFilter({ ...filter, type: (e.target.value || undefined) as ExerciseType })
            }
          >
            <option value="">Alle</option>
            {LIBRARY_TYPES.map((t) => (
              <option key={t} value={t}>
                {UNIT[t]}
              </option>
            ))}
          </select>
        </div>
        <div className={styles.field}>
          <label htmlFor="library-kind">Blockart</label>
          <select
            id="library-kind"
            value={filter.blockKind ?? ''}
            onChange={(e) =>
              setFilter({ ...filter, blockKind: (e.target.value || undefined) as BlockKindKey })
            }
          >
            <option value="">Alle</option>
            {BLOCK_KINDS.map((kind) => (
              <option key={kind} value={kind}>
                {BLOCK_KIND_LABEL[kind]}
              </option>
            ))}
          </select>
        </div>
      </div>

      {error && <div className={styles.error}>{error}</div>}

      {results === undefined ? (
        <p className={styles.empty}>lädt …</p>
      ) : results === null ? (
        <div className={styles.error}>
          Bibliothek konnte nicht geladen werden — Backend erreichbar?
        </div>
      ) : results.length === 0 ? (
        <p className={styles.empty}>Keine passende Übung gefunden.</p>
      ) : (
        <div>
          {results.map((entry) => (
            <div key={entry.id} className={styles.item}>
              <button
                type="button"
                className={styles.row}
                disabled={picking}
                onClick={() => {
                  // One pick at a time: a second tap while photos copy would add the exercise twice.
                  setPicking(true);
                  void onPick(entry).finally(() => setPicking(false));
                }}
              >
                {entry.imageIds?.[0] && <Preview imageId={entry.imageIds[0]} />}
                <span className={styles.rowName}>{entry.name}</span>
                <span className={styles.rowSummary}>{summary(entry)}</span>
              </button>
              {entry.own ? (
                <button
                  type="button"
                  className={styles.side}
                  aria-label={`${entry.name} bearbeiten`}
                  onClick={() => onEdit(entry)}
                >
                  Bearbeiten
                </button>
              ) : entry.builtIn ? (
                onManagePhotos && (
                  <button
                    type="button"
                    className={styles.side}
                    aria-label={`Bilder von ${entry.name}`}
                    onClick={() => onManagePhotos(entry)}
                  >
                    Bilder
                  </button>
                )
              ) : (
                entry.removable && (
                  <button
                    type="button"
                    className={`${styles.side} ${styles.danger}`}
                    aria-label={`${entry.name} für alle entfernen`}
                    onClick={() => void remove(entry)}
                  >
                    Entfernen
                  </button>
                )
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
