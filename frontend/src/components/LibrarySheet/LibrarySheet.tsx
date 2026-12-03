import { useEffect, useState } from 'react';
import type { BlockKind, ExerciseType, LibraryExercise } from '../../types';
import { BLOCK_KINDS, BLOCK_KIND_LABEL, EXERCISE_TYPES, UNIT } from '../../data/constants';
import { searchLibrary, type LibraryFilter } from '../../api/library';
import styles from './LibrarySheet.module.scss';

/** Typing pauses this long before a search goes out, so each keystroke doesn't cost a request. */
const SEARCH_DELAY_MS = 250;

/** The library has no interval exercises, so filtering by that type would only ever show nothing. */
const LIBRARY_TYPES = EXERCISE_TYPES.filter((t) => t !== 'interval');

interface LibrarySheetProps {
  onPick: (entry: LibraryExercise) => void;
}

function summary(entry: LibraryExercise): string {
  return [
    UNIT[entry.type],
    entry.blockKind && BLOCK_KIND_LABEL[entry.blockKind],
    entry.uni && 'L/R',
  ]
    .filter(Boolean)
    .join(' · ');
}

export function LibrarySheet({ onPick }: LibrarySheetProps) {
  const [filter, setFilter] = useState<LibraryFilter>({ query: '' });
  // `undefined` until the first answer, `null` when the last search failed.
  const [results, setResults] = useState<LibraryExercise[] | null | undefined>(undefined);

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

  return (
    <div>
      <h2 className={styles.title}>Übungsbibliothek</h2>
      <div className={styles.sub}>
        Eine Übung antippen, um sie in den Block zu übernehmen. Die Namen sind englisch — danach
        kannst du sie wie jede andere Übung anpassen.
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
              setFilter({ ...filter, blockKind: (e.target.value || undefined) as BlockKind })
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
            <button
              key={entry.id}
              type="button"
              className={styles.row}
              onClick={() => onPick(entry)}
            >
              <span className={styles.rowName}>{entry.name}</span>
              <span className={styles.rowSummary}>{summary(entry)}</span>
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
