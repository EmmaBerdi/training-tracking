import { useState } from 'react';
import type { BlockKind, Plan, SessionType, WorkoutLog } from '../../types';
import { logsCsv, logsJson, plansJson } from '../../state/dataExport';
import { isLogged } from '../../state/history';
import { today } from '../../utils/date';
import { SAVE_RESULT, saveFile } from '../../utils/saveFile';
import styles from './DataExportSheet.module.scss';

interface DataExportSheetProps {
  plan: Plan;
  logs: WorkoutLog[];
  types: SessionType[];
  /** Empty until they have loaded; a plan file without them would lose each block's kind. */
  kinds: BlockKind[];
  /** A plan is being edited and differs from what is saved, which is what gets exported. */
  unsavedDraft: boolean;
  onClose: () => void;
}

/**
 * The account's data as files, made on the device from what it already holds: the plans in the
 * import format, the logs as a spreadsheet or as JSON.
 */
export function DataExportSheet({
  plan,
  logs,
  types,
  kinds,
  unsavedDraft,
  onClose,
}: DataExportSheetProps) {
  /** A file the share sheet wouldn't open for without another tap. */
  const [ready, setReady] = useState<File | null>(null);

  const hasLogs = logs.some(isLogged);

  const save = async (file: File) => {
    const result = await saveFile(file);
    setReady(result === SAVE_RESULT.needsTap ? file : null);
  };

  const json = (text: string, name: string) =>
    new File([text], `${name}-${today()}.json`, { type: 'application/json' });

  if (ready) {
    return (
      <>
        <h2 className={styles.title}>Datei ist fertig</h2>
        <div className={styles.sub}>Tippe, um sie zu sichern oder weiterzugeben.</div>
        <button type="button" className={styles.solid} onClick={() => void save(ready)}>
          Datei sichern
        </button>
        <button type="button" className={styles.ghost} onClick={() => setReady(null)}>
          Zurück
        </button>
      </>
    );
  }

  return (
    <>
      <h2 className={styles.title}>Daten exportieren</h2>
      <div className={styles.sub}>Eine eigene Sicherung, oder um Pläne weiterzugeben.</div>

      <section className={styles.group}>
        <h3 className={styles.overline}>Pläne</h3>
        <p className={styles.hint}>
          Im Format des Plan-Imports: lässt sich hier oder in einem anderen Konto wieder
          importieren. Fotos und Intervall-Timer sind nicht dabei.
        </p>
        {unsavedDraft && (
          <div className={styles.error}>
            Speichere oder verwirf zuerst deine Änderungen am Plan.
          </div>
        )}
        <button
          type="button"
          className={styles.outline}
          disabled={plan.days.length === 0 || kinds.length === 0 || unsavedDraft}
          onClick={() => void save(json(plansJson(plan, types, kinds), 'Trainingsplaene'))}
        >
          {plan.days.length === 0 ? 'Noch keine Pläne' : 'Pläne als JSON'}
        </button>
      </section>

      <section className={styles.group}>
        <h3 className={styles.overline}>Einträge</h3>
        <p className={styles.hint}>
          Jeder eingetragene Satz mit Datum, Plan und Übung — als Tabelle für Excel oder Numbers,
          oder als JSON. Nur zum Aufbewahren, nicht zum Importieren.
        </p>
        <div className={styles.row}>
          <button
            type="button"
            className={styles.rowButton}
            disabled={!hasLogs}
            onClick={() =>
              void save(
                new File([logsCsv(plan, logs, types)], `Trainingseintraege-${today()}.csv`, {
                  type: 'text/csv',
                }),
              )
            }
          >
            Tabelle (CSV)
          </button>
          <button
            type="button"
            className={styles.rowButton}
            disabled={!hasLogs}
            onClick={() => void save(json(logsJson(plan, logs, types), 'Trainingseintraege'))}
          >
            JSON
          </button>
        </div>
        {!hasLogs && <p className={styles.hint}>Noch nichts eingetragen.</p>}
      </section>

      <button type="button" className={styles.ghost} onClick={onClose}>
        Fertig
      </button>
    </>
  );
}
