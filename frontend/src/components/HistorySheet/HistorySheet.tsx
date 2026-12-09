import { useState } from 'react';
import type { Plan, SessionType, WorkoutLog } from '../../types';
import { historyEntries, type HistoryEntry } from '../../state/history';
import { EFFORT_LABEL, SET_KIND, SIDE_LABEL, UNIT } from '../../data/constants';
import { formatDate, formatMonthLabel, formatWeekday } from '../../utils/date';
import { sessionTypeAccent } from '../../utils/cssVar';
import { formatSet } from '../../utils/format';
import styles from './HistorySheet.module.scss';

interface HistorySheetProps {
  plan: Plan;
  logs: WorkoutLog[];
  types: SessionType[];
}

/** Rendered a page at a time: years of training would otherwise all go into the sheet at once. */
const PAGE = 30;

const monthOf = (iso: string) => iso.slice(0, 7);

function monthLabel(iso: string): string {
  const [y, m] = iso.split('-').map(Number);
  return formatMonthLabel(new Date(y, m - 1, 1));
}

/** Every logged workout, newest first; tapping one shows what was entered. */
export function HistorySheet({ plan, logs, types }: HistorySheetProps) {
  const entries = historyEntries(plan, logs);
  const [shown, setShown] = useState(PAGE);
  const [open, setOpen] = useState<string | null>(null);

  const typeById = new Map(types.map((t) => [t.id, t]));
  const keyOf = (e: HistoryEntry) => `${e.date}-${e.dayId}`;
  const visible = entries.slice(0, shown);

  return (
    <>
      <h2 className={styles.title}>Verlauf</h2>
      <div className={styles.sub}>
        {entries.length === 1 ? '1 Training' : `${entries.length} Trainings`} eingetragen
      </div>

      {entries.length === 0 && (
        <p className={styles.emptyNote}>
          Noch nichts eingetragen. Sobald du einen Satz einträgst, steht das Training hier.
        </p>
      )}

      {visible.map((entry, i) => {
        const key = keyOf(entry);
        const expanded = open === key;
        const newMonth = i === 0 || monthOf(visible[i - 1].date) !== monthOf(entry.date);
        return (
          <div key={key}>
            {newMonth && <h3 className={styles.overline}>{monthLabel(entry.date)}</h3>}
            <button
              type="button"
              className={styles.row}
              style={sessionTypeAccent(entry.day && typeById.get(entry.day.sessionTypeId))}
              aria-expanded={expanded}
              onClick={() => setOpen(expanded ? null : key)}
            >
              <span className={styles.dot} aria-hidden="true" />
              <span className={styles.text}>
                <span className={styles.label}>{entry.day?.title ?? 'Gelöschter Plan'}</span>
                <span className={styles.meta}>
                  {formatWeekday(entry.date)} {formatDate(entry.date)}
                  {entry.exercises.length > 0 &&
                    ` · ${entry.exercises.length === 1 ? '1 Übung' : `${entry.exercises.length} Übungen`}`}
                </span>
              </span>
              <span className={styles.chevron} aria-hidden="true">
                {expanded ? '−' : '+'}
              </span>
            </button>

            {expanded && (
              <div className={styles.detail}>
                {entry.exercises.length === 0 ? (
                  <p className={styles.emptyNote}>
                    Der Plan ist gelöscht — seine eingetragenen Werte sind damit nicht mehr da.
                  </p>
                ) : (
                  entry.exercises.map(({ exercise, lines, rating }) => (
                    <div key={exercise.id} className={styles.exercise}>
                      <div className={styles.exName}>
                        {exercise.name}
                        <span className={styles.unit}>
                          {UNIT[exercise.type]}
                          {rating && ` · ${EFFORT_LABEL[rating.effort]}`}
                        </span>
                      </div>
                      {lines.map((line) => (
                        <div key={`${line.side}-${line.kind}`} className={styles.line}>
                          {(line.side !== 'B' || line.kind === SET_KIND.warmup) && (
                            <span className={styles.lineTag}>
                              {[SIDE_LABEL[line.side], line.kind === SET_KIND.warmup && 'Aufwärmen']
                                .filter(Boolean)
                                .join(' · ')}
                            </span>
                          )}
                          {line.sets.map((s) => formatSet(s.value, s.reps)).join(' · ')}
                        </div>
                      ))}
                    </div>
                  ))
                )}
              </div>
            )}
          </div>
        );
      })}

      {entries.length > shown && (
        <button type="button" className={styles.ghost} onClick={() => setShown((n) => n + PAGE)}>
          Ältere anzeigen
        </button>
      )}
    </>
  );
}
