import { useState } from 'react';
import type { Day } from '../../types';
import { API_FAILURE, type ApiFailure } from '../../api/base';
import { exportPlans, MAX_EXPORT_PLANS } from '../../api/plans';
import { today } from '../../utils/date';
import { SAVE_RESULT, saveFile } from '../../utils/saveFile';
import styles from './PlanExportSheet.module.scss';

interface PlanExportSheetProps {
  days: Day[];
  /** Resolves once the plan's edits are saved: `false` when some are still only on the device. */
  settled: () => Promise<boolean>;
  /** A plan is being edited and differs from what is saved, which is all the server can print. */
  unsavedDraft: boolean;
  onClose: () => void;
}

function failureMessage(kind: ApiFailure): string {
  if (kind === API_FAILURE.offline) return 'Offline — die PDF entsteht auf dem Server.';
  if (kind === API_FAILURE.invalid) {
    return 'Ein Plan fehlt auf dem Server — App neu laden und noch einmal versuchen.';
  }
  return 'PDF erstellen fehlgeschlagen — Backend erreichbar?';
}

/** The chosen plans as one PDF, built by the server so it is a real file on every device. */
export function PlanExportSheet({ days, settled, unsavedDraft, onClose }: PlanExportSheetProps) {
  const [picked, setPicked] = useState<Set<string>>(() => new Set(days.map((d) => d.id)));
  const [warmup, setWarmup] = useState(true);
  const [notes, setNotes] = useState(true);
  const [logColumns, setLogColumns] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  /** A finished PDF the share sheet wouldn't open for without another tap. */
  const [ready, setReady] = useState<File | null>(null);

  const all = days.length > 0 && picked.size === days.length;
  const tooMany = picked.size > MAX_EXPORT_PLANS;

  const toggle = (dayId: string) =>
    setPicked((prev) => {
      const next = new Set(prev);
      if (!next.delete(dayId)) next.add(dayId);
      return next;
    });

  const save = async (pdf: File) => {
    const result = await saveFile(pdf);
    setBusy(false);
    if (result === SAVE_RESULT.needsTap) setReady(pdf);
    else if (result === SAVE_RESULT.saved) onClose();
    else setReady(null);
  };

  const download = async () => {
    setError(null);
    setBusy(true);
    // The PDF is built from what the server has, so it has to have every edit made here first.
    if (!(await settled())) {
      setBusy(false);
      setError('Noch nicht alles gespeichert — die PDF geht, sobald die Verbindung wieder da ist.');
      return;
    }
    const dayKeys = days.filter((d) => picked.has(d.id)).map((d) => d.id);
    const result = await exportPlans(dayKeys, { warmup, notes, logColumns });
    if (!result.ok) {
      setBusy(false);
      setError(failureMessage(result.kind));
      return;
    }
    const pdf = new File([result.data], `Trainingsplaene-${today()}.pdf`, {
      type: 'application/pdf',
    });
    await save(pdf);
  };

  if (ready) {
    return (
      <>
        <h2 className={styles.title}>PDF ist fertig</h2>
        <div className={styles.sub}>Tippe, um sie zu sichern oder weiterzugeben.</div>
        <button type="button" className={styles.solid} onClick={() => save(ready)}>
          PDF sichern
        </button>
        <button type="button" className={styles.ghost} onClick={() => setReady(null)}>
          Zurück
        </button>
      </>
    );
  }

  return (
    <>
      <h2 className={styles.title}>Pläne als PDF</h2>
      <div className={styles.sub}>Eine Seite pro Plan — zum Ausdrucken oder Weitergeben.</div>

      {days.length === 0 ? (
        <p className={styles.emptyNote}>Noch keine Pläne.</p>
      ) : (
        <>
          <section className={styles.group}>
            <h3 className={styles.overline}>Pläne</h3>
            <label className={styles.checkRow}>
              <input
                type="checkbox"
                checked={all}
                ref={(el) => {
                  if (el) el.indeterminate = picked.size > 0 && !all;
                }}
                onChange={() => setPicked(all ? new Set() : new Set(days.map((d) => d.id)))}
              />
              <span className={styles.all}>Alle</span>
            </label>
            {days.map((day) => (
              <label key={day.id} className={styles.checkRow}>
                <input
                  type="checkbox"
                  checked={picked.has(day.id)}
                  onChange={() => toggle(day.id)}
                />
                <span>{day.title}</span>
              </label>
            ))}
            {tooMany && (
              <div className={styles.hint}>Höchstens {MAX_EXPORT_PLANS} Pläne auf einmal.</div>
            )}
          </section>

          <section className={styles.group}>
            <h3 className={styles.overline}>Inhalt</h3>
            <label className={styles.checkRow}>
              <input
                type="checkbox"
                checked={warmup}
                onChange={(e) => setWarmup(e.target.checked)}
              />
              <span>Aufwärmen</span>
            </label>
            <label className={styles.checkRow}>
              <input type="checkbox" checked={notes} onChange={(e) => setNotes(e.target.checked)} />
              <span>Notizen und Beschreibungen</span>
            </label>
            <label className={styles.checkRow}>
              <input
                type="checkbox"
                checked={logColumns}
                onChange={(e) => setLogColumns(e.target.checked)}
              />
              <span>Leere Kästchen zum Mitschreiben</span>
            </label>
          </section>
        </>
      )}

      {unsavedDraft && (
        <div className={styles.error}>
          Speichere oder verwirf zuerst deine Änderungen am Plan — die PDF zeigt nur Gespeichertes.
        </div>
      )}
      {error && <div className={styles.error}>{error}</div>}

      {days.length > 0 && (
        <button
          type="button"
          className={styles.solid}
          onClick={download}
          disabled={busy || unsavedDraft || picked.size === 0 || tooMany}
        >
          {busy ? 'PDF wird erstellt …' : 'PDF herunterladen'}
        </button>
      )}
      <button type="button" className={styles.ghost} onClick={onClose}>
        Abbrechen
      </button>
    </>
  );
}
