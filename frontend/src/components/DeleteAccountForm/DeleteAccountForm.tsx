import { useState } from 'react';
import type { FormEvent } from 'react';
import { deleteAccount } from '../../api/account';
import styles from './DeleteAccountForm.module.scss';

interface DeleteAccountFormProps {
  /** Resolves once the plan's and logs' edits are saved: `false` when some are still only here. */
  settled: () => Promise<boolean>;
  /** Opens the plan PDF, to keep the plans on paper before they go. */
  onExportPlans: () => void;
  /** The account is locked and every session has ended. */
  onDeleted: () => void;
  onBack: () => void;
}

export function DeleteAccountForm({
  settled,
  onExportPlans,
  onDeleted,
  onBack,
}: DeleteAccountFormProps) {
  const [password, setPassword] = useState('');
  const [confirmed, setConfirmed] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setBusy(true);
    // Restoring the account brings back what the server has, so it has to have every edit first.
    if (!(await settled())) {
      setBusy(false);
      setError('Noch nicht alles gespeichert — bitte warten, bis die Verbindung wieder da ist.');
      return;
    }
    const result = await deleteAccount(password);
    setBusy(false);
    if (result === 'ok') onDeleted();
    else if (result === 'wrong-password') setError('Passwort ist falsch.');
    else if (result === 'last-admin') {
      setError('Du bist der einzige Admin — mach zuerst jemand anderen zum Admin.');
    } else setError('Löschen fehlgeschlagen — Backend erreichbar?');
  };

  return (
    <form onSubmit={handleSubmit}>
      <h2 className={styles.title}>Konto löschen</h2>
      <div className={styles.sub}>
        Alle Pläne, Einträge, Termine, Timer und Fotos werden gelöscht, und du wirst auf allen
        Geräten abgemeldet. 7 Tage lang kannst du das Konto noch über den Link wiederherstellen, den
        wir dir per E-Mail schicken.
      </div>

      <button type="button" className={styles.outline} onClick={onExportPlans}>
        Pläne vorher als PDF sichern
      </button>

      <div className={styles.field}>
        <label htmlFor="delete-password">Passwort</label>
        <input
          id="delete-password"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          required
        />
      </div>

      <label className={styles.checkRow}>
        <input
          type="checkbox"
          checked={confirmed}
          onChange={(e) => setConfirmed(e.target.checked)}
        />
        <span>Ich möchte mein Konto löschen</span>
      </label>

      {error && <div className={styles.error}>{error}</div>}

      <button
        type="submit"
        className={styles.dangerSolid}
        disabled={busy || !confirmed || !password}
      >
        Konto löschen
      </button>
      <button type="button" className={styles.ghost} onClick={onBack}>
        Zurück
      </button>
    </form>
  );
}
